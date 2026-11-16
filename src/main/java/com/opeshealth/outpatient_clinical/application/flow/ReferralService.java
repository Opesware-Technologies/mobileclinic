package com.opeshealth.outpatient_clinical.application.flow;

import static com.opeshealth.outpatient_clinical.application.flow.FlowSupport.*;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting.Key;
import com.opeshealth.outpatient_clinical.domain.flow.Referral;
import com.opeshealth.outpatient_clinical.domain.flow.Referral.*;
import com.opeshealth.outpatient_clinical.domain.flow.SchedulingCatalogue.ExternalPhysician;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Module 7 Referral & Care Coordination (D1310-D1314), BUILD from the blueprint: external physician directory, outbound referral from the sending facility,
 * strict closed loop (created, sent, accepted, seen, counter-referred, closed) with an append-only trail and outbox events. Reason and counter-referral text are
 * authored by the clinician; no letter wording is generated. The follow-up horizon is a clinic setting (UNSET = no overdue flag). Roles (placeholders, D37):
 * clinical work admin|clinician, directory writes admin.
 */
public class ReferralService {
    public record PhysicianInput(String displayName, String specialty, String organisation, String phone, String email, Boolean active) {}
    public record CreateInput(String patientId, String externalPhysicianId, String destinationFacilityName, CareLevel careLevel, String reasonText, Boolean transportRequired, String transportDetails) {}
    /** A worklist row: {@code overdue} is null while referral_followup_days is UNSET. */
    public record OpenRow(Referral referral, long ageDays, Boolean overdue) {}

    private final TenantScopedTransactions tx;
    private final ReferralRepository repo;
    private final FlowSettingsService settings;
    private final PatientDirectory patients;
    private final OutpatientEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public ReferralService(TenantScopedTransactions tx, ReferralRepository repo, FlowSettingsService settings, PatientDirectory patients, OutpatientEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.settings = settings; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public ReferralService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public void authorizeClinical(TenantContext ctx) { requireRole(ctx, CLINICAL_ROLES); }

    // ---- external physician directory ----
    public ExternalPhysician createPhysician(TenantContext ctx, PhysicianInput in, String key) {
        requireRole(ctx, CONFIG_ROLES);
        requireKey(key);
        if (in == null) throw invalid("body is required");
        String name = required(in.displayName(), 200, "displayName");
        String spec = optional(in.specialty(), 120, "specialty"), org = optional(in.organisation(), 200, "organisation"), ph = optional(in.phone(), 60, "phone"), em = optional(in.email(), 200, "email");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("extphys|" + in);
            var prior = replay(idempotency, ctx, key, hash, id -> repo.findPhysician(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource")));
            if (prior.isPresent()) return prior.get();
            Instant now = now();
            ExternalPhysician p = new ExternalPhysician(UUID.randomUUID().toString(), name, spec, org, ph, em, in.active() == null || in.active(), ctx.actorId(), now, now, 1);
            repo.insertPhysician(ctx.tenantId(), p);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", p.id(), "External physician directory entry " + p.id() + " created");
            if (idempotency != null) idempotency.remember(ctx.tenantId(), key, hash, p.id());
            return p;
        });
    }

    public ExternalPhysician updatePhysician(TenantContext ctx, String id, PhysicianInput in, long ifMatch) {
        requireRole(ctx, CONFIG_ROLES);
        if (in == null) throw invalid("body is required");
        String name = required(in.displayName(), 200, "displayName");
        String spec = optional(in.specialty(), 120, "specialty"), org = optional(in.organisation(), 200, "organisation"), ph = optional(in.phone(), 60, "phone"), em = optional(in.email(), 200, "email");
        return tx.execute(ctx, () -> {
            ExternalPhysician cur = repo.findPhysician(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "directory entry not found"));
            checkVersion(cur.version(), ifMatch);
            ExternalPhysician n = new ExternalPhysician(id, name, spec, org, ph, em, in.active() == null ? cur.active() : in.active(), cur.createdBy(), cur.createdAt(), now(), cur.version() + 1);
            if (!repo.updatePhysician(ctx.tenantId(), n, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "directory entry changed concurrently");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", id, "External physician directory entry " + id + " updated (version " + n.version() + ")");
            return n;
        });
    }

    public ExternalPhysician getPhysician(TenantContext ctx, String id) {
        requireRole(ctx, CLINICAL_ROLES);
        return tx.execute(ctx, () -> repo.findPhysician(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "directory entry not found")));
    }

    public ReferralRepository.Page<ExternalPhysician> physicians(TenantContext ctx, String namePrefix, boolean activeOnly, String cursor, int limit) {
        requireRole(ctx, CLINICAL_ROLES);
        return tx.execute(ctx, () -> repo.physicians(ctx.tenantId(), namePrefix, activeOnly, cursor, Math.max(1, Math.min(limit, 200))));
    }

    // ---- referrals ----
    public Referral create(TenantContext ctx, CreateInput in, String key) {
        requireRole(ctx, CLINICAL_ROLES);
        requireKey(key);
        if (in == null) throw invalid("body is required");
        String pat = required(in.patientId(), 120, "patientId"), reason = required(in.reasonText(), 2000, "reasonText");
        String phys = optional(in.externalPhysicianId(), 120, "externalPhysicianId"), dest = optional(in.destinationFacilityName(), 200, "destinationFacilityName");
        if (phys == null && dest == null) throw invalid("externalPhysicianId or destinationFacilityName is required");
        boolean transport = Boolean.TRUE.equals(in.transportRequired());
        String tdet = optional(in.transportDetails(), 1000, "transportDetails");
        if (!transport && tdet != null) throw invalid("transportDetails requires transportRequired");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("referral|" + in);
            var prior = replay(idempotency, ctx, key, hash, id -> loadAllowed(ctx, id));
            if (prior.isPresent()) return visible(ctx, prior.get(), prior.get().sendingFacilityId());
            PatientSummary pt = patients.find(ctx, pat).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
            facility(ctx, pt.facilityId());
            if (phys != null) {
                ExternalPhysician p = repo.findPhysician(ctx.tenantId(), phys).orElseThrow(() -> invalid("unknown externalPhysicianId"));
                if (!p.active()) throw invalid("directory entry is inactive");
            }
            Instant now = now();
            Referral r = new Referral(UUID.randomUUID().toString(), pt.facilityId(), pt.id(), phys, dest, in.careLevel(), reason, transport, tdet, Status.CREATED, null, null, null, ctx.actorId(), now, now, 1, List.of());
            repo.insert(ctx.tenantId(), r, new Event(1, null, "created", ctx.actorId(), now, null));
            publish(ctx, r, "created");
            if (idempotency != null) idempotency.remember(ctx.tenantId(), key, hash, r.id());
            return repo.find(ctx.tenantId(), r.id()).orElseThrow();
        });
    }

    public Referral get(TenantContext ctx, String id) { requireRole(ctx, CLINICAL_ROLES); return tx.execute(ctx, () -> loadAllowed(ctx, id)); }

    public ReferralRepository.Page<Referral> list(TenantContext ctx, ReferralRepository.Filter f, String cursor, int limit) {
        requireRole(ctx, CLINICAL_ROLES);
        return tx.execute(ctx, () -> repo.page(ctx.tenantId(), f, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    /** Closed-loop worklist: every referral not yet closed, oldest first, with its age and (only when the follow-up days setting exists) an overdue flag. */
    public List<OpenRow> worklist(TenantContext ctx, int limit) {
        requireRole(ctx, CLINICAL_ROLES);
        return tx.execute(ctx, () -> {
            Integer days = settings.intValue(ctx.tenantId(), Key.REFERRAL_FOLLOWUP_DAYS).orElse(null);
            Instant now = now();
            return repo.open(ctx.tenantId(), ctx.allowedFacilityIds(), Math.max(1, Math.min(limit, 200))).stream().map(r -> {
                long age = Duration.between(r.createdAt(), now).toDays();
                return new OpenRow(r, age, days == null ? null : age > days);
            }).toList();
        });
    }

    public Referral transition(TenantContext ctx, String id, Referral.Action action, String note, long ifMatch) {
        requireRole(ctx, CLINICAL_ROLES);
        if (action == null) throw invalid("action is required");
        String n = optional(note, 500, "note");
        return tx.execute(ctx, () -> {
            Referral cur = loadAllowed(ctx, id);
            Status to = action.from(cur.status()).orElseThrow(() -> conflict("action " + action.db() + " is not allowed from status " + cur.status().db()));
            checkVersion(cur.version(), ifMatch);
            return move(ctx, cur, cur.moved(to, now()), ifMatch, n, action.db());
        });
    }

    /** The receiving side's written return to the sending facility: seen -> counter_referred. Text is the clinician's own; nothing is generated. */
    public Referral counterReferral(TenantContext ctx, String id, String summary, long ifMatch) {
        requireRole(ctx, CLINICAL_ROLES);
        String s = required(summary, 4000, "summary");
        return tx.execute(ctx, () -> {
            Referral cur = loadAllowed(ctx, id);
            if (!Referral.canCounterRefer(cur.status())) throw conflict("a counter-referral needs a referral in status seen (now " + cur.status().db() + ")");
            checkVersion(cur.version(), ifMatch);
            return move(ctx, cur, cur.counterReferred(s, ctx.actorId(), now()), ifMatch, null, "counter_referral");
        });
    }

    private Referral move(TenantContext ctx, Referral cur, Referral next, long ifMatch, String note, String what) {
        int seq = cur.history().isEmpty() ? 1 : cur.history().get(cur.history().size() - 1).seq() + 1;
        if (!repo.update(ctx.tenantId(), next, ifMatch, new Event(seq, cur.status().db(), next.status().db(), ctx.actorId(), next.updatedAt(), note))) throw new Failure(Kind.VERSION_CONFLICT, "referral changed concurrently");
        publish(ctx, next, what);
        return repo.find(ctx.tenantId(), next.id()).orElseThrow();
    }

    private void publish(TenantContext ctx, Referral r, String what) {
        FlowEvents.publish(events, ctx, r.sendingFacilityId(), r.id(), "referral", what, "patientId", r.patientId(), "status", r.status().db());
    }

    private Referral loadAllowed(TenantContext ctx, String id) {
        Referral r = repo.find(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "referral not found"));
        facility(ctx, r.sendingFacilityId());
        return r;
    }

    private Instant now() { return micros(Instant.now(clock)); }

    /** Replay re-check (D521): a stored result is only returned to a caller who may still access its facility. */
    private static <T> T visible(TenantContext ctx, T v, String facilityId) { facility(ctx, facilityId); return v; }
}
