package com.opeshealth.governance.application.roi;

import com.opeshealth.governance.application.GovernanceEvents;
import com.opeshealth.governance.application.PatientDirectory;
import com.opeshealth.governance.domain.roi.Roi.*;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Module 78 release of information (verification required, from memory: HIPAA Privacy Rule 45 CFR 164.528 accounting of disclosures, 164.514(h) verification, 164.508 authorization, 164.502(b) minimum
 * necessary; rules 'pending' in docs/CERTIFICATION_REGISTER.md). Role before body; facility on every call and replay; create idempotent; each transition If-Match guarded; audit records ids and states only
 * (never the purpose, the requester or the patient name). Releasing writes the disclosure accounting row in the same transaction.
 */
public class RoiService {
    /** Placeholder roles (docs/CLINICAL_REVIEW_TODO.md): any staff desk logs a request; only the clinic admin checks authority, redacts, decides and releases. */
    public static final Set<String> REQUEST_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "lab_technician", "radiographer", "cashier");
    public static final Set<String> MANAGE_ROLES = Set.of("admin");

    public record CreateInput(String facilityId, String patientId, String requesterName, RequesterKind requesterKind, String purpose) {}
    public record ReleaseInput(String recipientName, String recipientAddress, String description) {}

    private final TenantScopedTransactions tx;
    private final RoiRepository repo;
    private final PatientDirectory patients;
    private final GovernanceEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public RoiService(TenantScopedTransactions tx, RoiRepository repo, PatientDirectory patients, GovernanceEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public RoiService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public void authorizeRequest(TenantContext ctx) { requireRole(ctx, REQUEST_ROLES); }
    public void authorizeManage(TenantContext ctx) { requireRole(ctx, MANAGE_ROLES); }

    public Request create(TenantContext ctx, CreateInput in, String key) {
        requireRole(ctx, REQUEST_ROLES);
        if (key == null || key.isBlank()) throw invalid("Idempotency-Key header is required");
        if (in == null) throw invalid("body is required");
        String facility = text(in.facilityId(), 64, "facilityId"), patient = text(in.patientId(), 120, "patientId");
        String name = text(in.requesterName(), 200, "requesterName"), purpose = text(in.purpose(), 1000, "purpose");
        if (in.requesterKind() == null) throw invalid("requesterKind is required");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("roi|" + in);
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Request replayed = repo.find(ctx.tenantId(), prior.get().resultId(), false).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                requireFacility(ctx, replayed.facilityId());
                return replayed;
            }
            requireFacility(ctx, facility);
            var pt = patients.find(systemLookup(ctx), patient).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
            if (!pt.facilityId().equals(facility)) throw invalid("the patient belongs to another facility");
            Instant now = now();
            Request r = new Request(UUID.randomUUID().toString(), facility, patient, name, in.requesterKind(), purpose, Status.REQUESTED, null, null, null, null, null, null, null, null, ctx.actorId(), now, now, 1);
            repo.insert(ctx.tenantId(), r);
            audit.record(ctx, facility, "GENERATE_DOCUMENT", r.id(), "ROI request " + r.id() + " logged");
            publish(ctx, r, "requested");
            idempotency.remember(ctx.tenantId(), key, hash, r.id());
            return r;
        });
    }

    public Request get(TenantContext ctx, String id) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> load(ctx, id, false));
    }

    public RoiRepository.Page list(TenantContext ctx, Status status, String cursor, int limit) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> repo.page(ctx.tenantId(), status, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    /** requested -> authority_checked: the checker states, in words, how the requester's identity and authority were verified (45 CFR 164.514(h)). */
    public Request checkAuthority(TenantContext ctx, String id, long ifMatch, String basis) {
        requireRole(ctx, MANAGE_ROLES);
        String b = text(basis, 1000, "authorityBasis");
        return tx.execute(ctx, () -> {
            Request cur = load(ctx, id, true);
            check(cur, ifMatch);
            if (cur.status() != Status.REQUESTED) throw new Failure(Kind.STATE_CONFLICT, "authority is checked on a requested item (it is " + cur.status().db() + ")");
            Instant now = now();
            save(ctx, new Request(id, cur.facilityId(), cur.patientId(), cur.requesterName(), cur.requesterKind(), cur.purpose(), Status.AUTHORITY_CHECKED, b, ctx.actorId(), now, null, null, null, null, null,
                    cur.createdBy(), cur.createdAt(), now, cur.version()), ifMatch);
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "ROI request " + id + " authority checked");
            publish(ctx, cur, "authority_checked");
            return load(ctx, id, false);
        });
    }

    /** Records a part of the record withheld or masked (minimum necessary); allowed until release. */
    public Redaction addRedaction(TenantContext ctx, String id, String itemRef, String reason) {
        requireRole(ctx, MANAGE_ROLES);
        String ref = text(itemRef, 200, "itemRef"), why = text(reason, 500, "reason");
        return tx.execute(ctx, () -> {
            Request cur = load(ctx, id, true);
            if (cur.status() == Status.RELEASED || cur.status() == Status.DENIED) throw new Failure(Kind.STATE_CONFLICT, "a " + cur.status().db() + " request cannot be redacted");
            Redaction r = new Redaction(UUID.randomUUID().toString(), id, ref, why, ctx.actorId(), now());
            repo.insertRedaction(ctx.tenantId(), r);
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "ROI request " + id + " redaction " + r.id() + " recorded");
            return r;
        });
    }

    public List<Redaction> redactions(TenantContext ctx, String id) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> { load(ctx, id, false); return repo.redactions(ctx.tenantId(), id); });
    }

    public Request approve(TenantContext ctx, String id, long ifMatch) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> {
            Request cur = load(ctx, id, true);
            check(cur, ifMatch);
            if (cur.status() != Status.AUTHORITY_CHECKED) throw new Failure(Kind.STATE_CONFLICT, "only a request whose authority is checked can be approved (it is " + cur.status().db() + ")");
            Instant now = now();
            save(ctx, new Request(id, cur.facilityId(), cur.patientId(), cur.requesterName(), cur.requesterKind(), cur.purpose(), Status.APPROVED, cur.authorityBasis(), cur.authorityCheckedBy(),
                    cur.authorityCheckedAt(), ctx.actorId(), now, null, null, null, cur.createdBy(), cur.createdAt(), now, cur.version()), ifMatch);
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "ROI request " + id + " approved");
            publish(ctx, cur, "approved");
            return load(ctx, id, false);
        });
    }

    public Request deny(TenantContext ctx, String id, long ifMatch, String reason) {
        requireRole(ctx, MANAGE_ROLES);
        String why = text(reason, 1000, "reason");
        return tx.execute(ctx, () -> {
            Request cur = load(ctx, id, true);
            check(cur, ifMatch);
            if (cur.status() == Status.RELEASED || cur.status() == Status.DENIED) throw new Failure(Kind.STATE_CONFLICT, "a " + cur.status().db() + " request cannot be denied");
            Instant now = now();
            save(ctx, new Request(id, cur.facilityId(), cur.patientId(), cur.requesterName(), cur.requesterKind(), cur.purpose(), Status.DENIED, cur.authorityBasis() == null ? "n/a" : cur.authorityBasis(),
                    cur.authorityCheckedBy(), cur.authorityCheckedAt(), ctx.actorId(), now, why, null, null, cur.createdBy(), cur.createdAt(), now, cur.version()), ifMatch);
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "ROI request " + id + " denied");
            publish(ctx, cur, "denied");
            return load(ctx, id, false);
        });
    }

    /** approved -> released, writing the accounting-of-disclosures row (date, recipient, description, purpose) in the same transaction. */
    public Disclosure release(TenantContext ctx, String id, long ifMatch, ReleaseInput in) {
        requireRole(ctx, MANAGE_ROLES);
        if (in == null) throw invalid("body is required");
        String recipient = text(in.recipientName(), 200, "recipientName"), desc = text(in.description(), 1000, "description");
        String address = in.recipientAddress() == null || in.recipientAddress().isBlank() ? null : text(in.recipientAddress(), 500, "recipientAddress");
        return tx.execute(ctx, () -> {
            Request cur = load(ctx, id, true);
            check(cur, ifMatch);
            if (cur.status() != Status.APPROVED) throw new Failure(Kind.STATE_CONFLICT, "only an approved request can be released (it is " + cur.status().db() + ")");
            Instant now = now();
            save(ctx, new Request(id, cur.facilityId(), cur.patientId(), cur.requesterName(), cur.requesterKind(), cur.purpose(), Status.RELEASED, cur.authorityBasis(), cur.authorityCheckedBy(),
                    cur.authorityCheckedAt(), cur.decidedBy(), cur.decidedAt(), null, ctx.actorId(), now, cur.createdBy(), cur.createdAt(), now, cur.version()), ifMatch);
            Disclosure d = new Disclosure(UUID.randomUUID().toString(), cur.facilityId(), cur.patientId(), id, now, recipient, address, desc, cur.purpose(), ctx.actorId());
            repo.insertDisclosure(ctx.tenantId(), d);
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "ROI request " + id + " released, disclosure " + d.id());
            publish(ctx, cur, "released");
            return d;
        });
    }

    /** Accounting of disclosures for one patient over [from, to) (either end optional: no built-in period). */
    public List<Disclosure> accounting(TenantContext ctx, String patientId, Instant from, Instant to) {
        requireRole(ctx, MANAGE_ROLES);
        String p = text(patientId, 120, "patientId");
        return tx.execute(ctx, () -> repo.disclosures(ctx.tenantId(), p, from, to, ctx.allowedFacilityIds(), 500));
    }

    // ---- helpers ------------------------------------------------------------------------------------------------------------------
    private Request load(TenantContext ctx, String id, boolean forUpdate) {
        Request r = repo.find(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "request not found"));
        requireFacility(ctx, r.facilityId());
        return r;
    }

    private static void check(Request cur, long ifMatch) {
        if (cur.version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
    }

    private void save(TenantContext ctx, Request next, long ifMatch) {
        if (!repo.update(ctx.tenantId(), next, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "request changed concurrently");
    }

    /** Ids and the event name only: no requester, purpose or patient leaves the module. */
    private void publish(TenantContext ctx, Request r, String what) {
        events.publish(ctx, r.facilityId(), r.id(), "roi_request", "governance.roi_request." + what, "{\"requestId\":\"" + r.id() + "\",\"event\":\"" + what + "\"}");
    }

    /** Existence and facility match of the patient only; same tenant, facilities and actor, internal system role (the narrow summary is closed to some staff desks). */
    private static TenantContext systemLookup(TenantContext ctx) {
        return new TenantContext(ctx.tenantId(), ctx.allowedFacilityIds(), ctx.actorId(), Set.of("system"), ctx.mfaVerified());
    }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static String text(String v, int max, String what) {
        if (v == null || v.isBlank()) throw invalid(what + " is required");
        if (v.length() > max) throw invalid(what + " too long (max " + max + ")");
        return v;
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static Failure invalid(String m) { return new Failure(Kind.INVALID, m); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }
}
