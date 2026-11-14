package com.opeshealth.patient_access.application;

import com.opeshealth.patient_access.application.DuplicateRepository.Candidate;
import com.opeshealth.patient_access.application.DuplicateRepository.Request;
import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.patient_access.domain.DuplicateMatcher;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Duplicate DETECTION (read only) and merge-REQUEST records (D180-D184). Nothing here merges, moves or changes patient data: a request is a
 * pending_review record that an admin can approve or reject; merge execution is an owner decision (docs/CLINICAL_REVIEW_TODO.md).
 * Role mapping (configurable placeholder): detect/read/request = admin|clinician, decide = admin and never the requester.
 */
public class DuplicateService {
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician");
    public static final Set<String> REQUEST_ROLES = Set.of("admin", "clinician");
    public static final Set<String> DECIDE_ROLES = Set.of("admin");

    private final TenantScopedTransactions tx;
    private final DuplicateRepository repo;
    private final PatientRepository patients;
    private final IdempotencyStore idempotency;
    private final Clock clock;

    public DuplicateService(TenantScopedTransactions tx, DuplicateRepository repo, PatientRepository patients, IdempotencyStore idempotency, Clock clock) {
        this.tx = tx;
        this.repo = repo;
        this.patients = patients;
        this.idempotency = idempotency;
        this.clock = clock;
    }

    public record CandidatePage(List<Candidate> items, String nextCursor) {}

    public CandidatePage candidates(TenantContext ctx, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        int l = Math.max(1, Math.min(limit, 200));
        String[] after = cursor == null || cursor.isBlank() ? new String[] {null, null} : decode(cursor);
        List<Candidate> rows = tx.execute(ctx, () -> repo.candidates(ctx.tenantId(), ctx.allowedFacilityIds(), after[0], after[1], l + 1));
        String next = null;
        if (rows.size() > l) {
            rows = rows.subList(0, l);
            Candidate last = rows.get(l - 1);
            next = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString((last.a().id() + "\n" + last.b().id()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        return new CandidatePage(rows, next);
    }

    private static String[] decode(String cursor) {
        try {
            String[] p = new String(java.util.Base64.getUrlDecoder().decode(cursor), java.nio.charset.StandardCharsets.UTF_8).split("\n", 2);
            if (p.length != 2) throw new IllegalArgumentException();
            return p;
        } catch (IllegalArgumentException e) {
            throw new PatientAccessException(Kind.INVALID, "invalid cursor");
        }
    }

    /** Records a merge request for a pair that MATCHES by the ported rule (re-verified server-side) and that the caller may see. Idempotent by key. */
    public Request requestMerge(TenantContext ctx, String patientIdA, String patientIdB, String reason, String idempotencyKey) {
        requireRole(ctx, REQUEST_ROLES);
        if (patientIdA == null || patientIdB == null || patientIdA.isBlank() || patientIdB.isBlank()) throw new PatientAccessException(Kind.INVALID, "two patient ids are required");
        if (patientIdA.equals(patientIdB)) throw new PatientAccessException(Kind.INVALID, "a patient cannot be a duplicate of itself");
        if (reason == null || reason.isBlank()) throw new PatientAccessException(Kind.INVALID, "reason is required");
        if (reason.length() > 500) throw new PatientAccessException(Kind.INVALID, "reason too long (max 500)");
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new PatientAccessException(Kind.INVALID, "Idempotency-Key header is required");
        String lo = patientIdA.compareTo(patientIdB) < 0 ? patientIdA : patientIdB;
        String hi = lo.equals(patientIdA) ? patientIdB : patientIdA;
        return tx.execute(ctx, () -> {
            String hash = IdempotencyStore.sha256(lo + "|" + hi + "|" + reason);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new PatientAccessException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return load(ctx, prior.get().resultId());
            }
            Patient a = visible(ctx, lo);
            Patient b = visible(ctx, hi);
            List<String> matched = DuplicateMatcher.matchedFields(a.nationalHealthId(), a.phone(), b.nationalHealthId(), b.phone());
            if (matched.isEmpty()) throw new PatientAccessException(Kind.INVALID, "the two patients do not match");
            String id = UUID.randomUUID().toString();
            String facility = a.facilityId() != null ? a.facilityId() : b.facilityId();
            Instant now = Instant.now(clock);
            if (!repo.insertRequest(ctx.tenantId(), id, facility, lo, hi, matched, reason.trim(), ctx.actorId(), now)) {
                throw new PatientAccessException(Kind.INVALID, "a merge request already exists for this pair");
            }
            repo.publish(ctx.tenantId(), facility, id, "patient_access.merge_request.created", "{\"requestId\":\"" + id + "\"}");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, id);
            return load(ctx, id);
        });
    }

    /** Admin only; never the requester. Records the review decision; no data is moved or changed. */
    public Request decide(TenantContext ctx, String requestId, boolean approve, String note) {
        requireRole(ctx, DECIDE_ROLES);
        if (note == null || note.isBlank()) throw new PatientAccessException(Kind.INVALID, "note is required");
        if (note.length() > 500) throw new PatientAccessException(Kind.INVALID, "note too long (max 500)");
        return tx.execute(ctx, () -> {
            Request r = load(ctx, requestId);
            if (r.requestedBy().equals(ctx.actorId())) throw new PatientAccessException(Kind.FORBIDDEN, "the requester cannot decide their own merge request");
            if (!repo.insertDecision(ctx.tenantId(), requestId, approve ? "approved" : "rejected", ctx.actorId(), note.trim(), Instant.now(clock))) {
                throw new PatientAccessException(Kind.INVALID, "merge request already decided");
            }
            repo.publish(ctx.tenantId(), r.facilityId(), requestId, "patient_access.merge_request.decided",
                    "{\"requestId\":\"" + requestId + "\",\"decision\":\"" + (approve ? "approved" : "rejected") + "\"}");
            return load(ctx, requestId);
        });
    }

    public Request get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> load(ctx, id));
    }

    public List<Request> list(TenantContext ctx, String status, String afterId, int limit) {
        requireRole(ctx, READ_ROLES);
        if (status != null && !Set.of("pending_review", "approved", "rejected").contains(status)) throw new PatientAccessException(Kind.INVALID, "invalid status");
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> repo.listRequests(ctx.tenantId(), ctx.allowedFacilityIds(), status, afterId, l));
    }

    /** NOT_FOUND (never FORBIDDEN) when either patient is outside the caller's facility scope, so existence is not disclosed. */
    private Request load(TenantContext ctx, String id) {
        Request r = repo.findRequest(ctx.tenantId(), id).orElseThrow(() -> new PatientAccessException(Kind.NOT_FOUND, "merge request not found"));
        if (!ctx.canAccessFacility(r.a().facilityId()) || !ctx.canAccessFacility(r.b().facilityId())) throw new PatientAccessException(Kind.NOT_FOUND, "merge request not found");
        return r;
    }

    private Patient visible(TenantContext ctx, String id) {
        Patient p = patients.find(ctx.tenantId(), id, false).orElseThrow(() -> new PatientAccessException(Kind.NOT_FOUND, "patient not found"));
        if (!ctx.canAccessFacility(p.facilityId())) throw new PatientAccessException(Kind.NOT_FOUND, "patient not found");
        return p;
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new PatientAccessException(Kind.FORBIDDEN, "role not permitted");
    }
}
