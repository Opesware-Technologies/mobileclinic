package com.opeshealth.patient_engagement.application;

import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.patient_engagement.application.EngagementRepository.Page;
import com.opeshealth.patient_engagement.domain.ContactOptOut;
import com.opeshealth.patient_engagement.domain.Engagement.Channel;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

/**
 * Contact opt-out register (module 48, BUILDING; no TypeScript). Roles (placeholders, owner decision): record, revoke and read = admin|clinician. Recording is idempotent per
 * (patient, channel): an existing active opt-out is returned unchanged. Opt-outs are revoked, never deleted.
 */
public class OptOutService {
    public static final Set<String> ROLES = Set.of("admin", "clinician");
    private static final int REASON_MAX = 300;

    private AuditRecorder audit = AuditRecorder.NONE;
    private final TenantScopedTransactions tx;
    private final OptOutRepository repo;
    private final PatientDirectory patients;
    private final EngagementEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public OptOutService(TenantScopedTransactions tx, OptOutRepository repo, PatientDirectory patients, EngagementEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public OptOutService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public ContactOptOut record(TenantContext ctx, String patientId, Channel channel, String reason, String key) {
        requireRole(ctx);
        if (patientId == null || patientId.isBlank()) throw new EngagementException(Kind.INVALID, "patientId is required");
        if (channel == null) throw new EngagementException(Kind.INVALID, "channel is required");
        if (reason != null && reason.length() > REASON_MAX) throw new EngagementException(Kind.INVALID, "reason is too long");
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("optout|" + patientId + "|" + channel + "|" + reason);
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    ContactOptOut replayed = repo.find(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                    if (!ctx.canAccessFacility(replayed.facilityId())) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");   // replay re-checks facility access
                    return replayed;
                }
            }
            PatientSummary pt = patients.find(ctx, patientId).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "patient not found"));
            if (!ctx.canAccessFacility(pt.facilityId())) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            ContactOptOut o = repo.findActive(ctx.tenantId(), patientId, channel).orElse(null);
            if (o == null) {
                o = new ContactOptOut(UUID.randomUUID().toString(), pt.facilityId(), patientId, channel, reason == null || reason.isBlank() ? null : reason.trim(), ctx.actorId(), now(), null, null);
                repo.insert(ctx.tenantId(), o);
                events.publish(ctx, o.facilityId(), o.id(), "contact_optout", "patient_engagement.contact_optout.recorded", "{\"optOutId\":\"" + o.id() + "\",\"channel\":\"" + channel.db() + "\"}");
                audit.record(ctx, o.facilityId(), "UPDATE_PATIENT", patientId, "Recorded contact opt-out " + o.id() + " (" + channel.db() + ")");
            }
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, o.id());
            return o;
        });
    }

    public ContactOptOut revoke(TenantContext ctx, String id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            ContactOptOut o = repo.find(ctx.tenantId(), id).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "opt-out not found"));
            if (!ctx.canAccessFacility(o.facilityId())) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (!o.active()) throw new EngagementException(Kind.INVALID, "opt-out is already revoked");
            repo.revoke(ctx.tenantId(), id, ctx.actorId(), now());
            events.publish(ctx, o.facilityId(), id, "contact_optout", "patient_engagement.contact_optout.revoked", "{\"optOutId\":\"" + id + "\",\"channel\":\"" + o.channel().db() + "\"}");
            audit.record(ctx, o.facilityId(), "UPDATE_PATIENT", o.patientId(), "Revoked contact opt-out " + id);
            return repo.find(ctx.tenantId(), id).orElseThrow();
        });
    }

    public ContactOptOut get(TenantContext ctx, String id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            ContactOptOut o = repo.find(ctx.tenantId(), id).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "opt-out not found"));
            if (!ctx.canAccessFacility(o.facilityId())) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return o;
        });
    }

    public Page<ContactOptOut> list(TenantContext ctx, String patientId, Boolean active, String cursor, int limit) {
        requireRole(ctx);
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(), patientId, active, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireRole(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new EngagementException(Kind.FORBIDDEN, "role not permitted");
    }
}
