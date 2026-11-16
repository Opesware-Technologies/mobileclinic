package com.opeshealth.patient_access.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.patient_access.domain.InsurancePolicy;
import com.opeshealth.patient_access.domain.InsurancePolicy.Status;
import com.opeshealth.patient_access.domain.InsuranceVerification;
import com.opeshealth.patient_access.domain.InsuranceVerification.Result;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;

/**
 * Insurance policies and their verification log. Same authorisation model as {@link PatientService} (role + facility, tenant by RLS).
 * Behaviour ported from offlineSqlEngine createInsurancePolicy (E:3158) / verifyInsurancePolicy (E:3174) with these deliberate changes:
 * the verifier is the authenticated actor (not client-supplied), the random "verification" is replaced by {@link InsurerEligibilityPort}
 * (ERROR when no insurer is configured), and an offline override requires a reason.
 */
public class InsuranceService {
    /** Tenant audit trail (D250); wired by the module configuration, {@link AuditRecorder#NONE} only where a test builds the service by hand. */
    private AuditRecorder audit = AuditRecorder.NONE;

    /** Wires the audit trail (D250). Returns this service. */
    public InsuranceService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    /** Message text kept from the TypeScript engine for manual overrides. */
    public static final String OVERRIDE_MESSAGE = "Manual override: Verified via paper certificate";

    private final TenantScopedTransactions tx;
    private final InsuranceRepository repo;
    private final PatientRepository patients;
    private final InsurerEligibilityPort eligibility;
    private final PatientService.Events events;
    private final Clock clock;
    private final IdempotencyStore idempotency;

    public InsuranceService(TenantScopedTransactions tx, InsuranceRepository repo, PatientRepository patients,
                            InsurerEligibilityPort eligibility, PatientService.Events events, Clock clock) {
        this(tx, repo, patients, eligibility, events, clock, null);
    }

    public InsuranceService(TenantScopedTransactions tx, InsuranceRepository repo, PatientRepository patients,
                            InsurerEligibilityPort eligibility, PatientService.Events events, Clock clock, IdempotencyStore idempotency) {
        this.idempotency = idempotency;
        this.tx = tx; this.repo = repo; this.patients = patients; this.eligibility = eligibility; this.events = events; this.clock = clock;
    }

    public InsurancePolicy enroll(TenantContext ctx, String patientId, InsurancePolicy draft) {
        return enroll(ctx, patientId, draft, null);
    }

    public InsurancePolicy enroll(TenantContext ctx, String patientId, InsurancePolicy draft, String idempotencyKey) {
        requireRole(ctx, PatientService.WRITE_ROLES);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyStore.sha256(patientId + "|" + draft);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) {
                        throw new PatientAccessException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    }
                    return policy(ctx, prior.get().resultId());
                }
            }
            Patient pt = patient(ctx, patientId);
            InsurancePolicy p = new InsurancePolicy(UUID.randomUUID().toString(), pt.facilityId(), patientId, draft.provider(), draft.policyNumber(),
                    draft.groupNumber(), draft.expiryDate(), draft.coverageLevel(), draft.status(), null, 1);
            try {
                repo.insertPolicy(ctx.tenantId(), p);
            } catch (DuplicateKeyException e) {
                throw new PatientAccessException(Kind.INVALID, "this patient already has that policy");
            }
            events.publish(ctx, pt.facilityId(), p.id(), "patient_access.insurance_policy.enrolled", "{\"policyId\":\"" + p.id() + "\"}");
            audit.record(ctx, pt.facilityId(), "ENROLL_INSURANCE", p.id(), "Enrolled insurance policy " + p.id());
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, p.id());
            return p;
        });
    }

    private static final java.util.regex.Pattern CLIENT_ID = java.util.regex.Pattern.compile("[A-Za-z0-9_-]{1,120}");

    /** Offline sync: enrols a policy under a client-supplied id. JOINS the caller's transaction (SyncService) and rejects via pre-checks, never via constraint errors (they would abort the batch). Idempotent for an identical existing policy; policy fields are immutable afterwards. */
    public InsurancePolicy syncEnroll(TenantContext ctx, String id, String patientId, InsurancePolicy draft) {
        requireRole(ctx, PatientService.WRITE_ROLES);
        if (id == null || !CLIENT_ID.matcher(id).matches()) throw new PatientAccessException(Kind.INVALID, "invalid policy id");
        return ((java.util.function.Supplier<InsurancePolicy>) () -> {
            if (repo.findPolicy(ctx.tenantId(), id).isPresent()) throw new PatientAccessException(Kind.INVALID, "policy already exists; fields are immutable (use verification)");
            Patient pt = patient(ctx, patientId);
            if (repo.policyExists(ctx.tenantId(), patientId, draft.provider().label(), draft.policyNumber())) throw new PatientAccessException(Kind.INVALID, "this patient already has that policy");
            InsurancePolicy p = new InsurancePolicy(id, pt.facilityId(), patientId, draft.provider(), draft.policyNumber(), draft.groupNumber(), draft.expiryDate(),
                    draft.coverageLevel(), draft.status(), null, 1);
            try {
                repo.insertPolicy(ctx.tenantId(), p);
            } catch (DuplicateKeyException e) {
                throw new PatientAccessException(Kind.INVALID, "this patient already has that policy");
            }
            events.publish(ctx, pt.facilityId(), p.id(), "patient_access.insurance_policy.enrolled", "{\"policyId\":\"" + p.id() + "\"}");
            audit.record(ctx, pt.facilityId(), "ENROLL_INSURANCE", p.id(), "Enrolled insurance policy " + p.id());
            return p;
        }).get();
    }

    /** Offline sync (joins the caller's transaction): a manual (paper certificate) verification recorded on a device. Server stamps time and actor; only overrides can happen offline. */
    public InsuranceVerification syncOfflineVerification(TenantContext ctx, String verificationId, String policyId, String reason) {
        requireRole(ctx, PatientService.WRITE_ROLES);
        if (verificationId == null || !CLIENT_ID.matcher(verificationId).matches()) throw new PatientAccessException(Kind.INVALID, "invalid verification id");
        if (reason == null || reason.isBlank()) throw new PatientAccessException(Kind.INVALID, "override reason is required");
        return ((java.util.function.Supplier<InsuranceVerification>) () -> {
            InsurancePolicy p = policy(ctx, policyId);
            Instant now = Instant.now(clock);
            if (repo.verificationExists(ctx.tenantId(), verificationId)) throw new PatientAccessException(Kind.INVALID, "verification already recorded");
            InsuranceVerification v = new InsuranceVerification(verificationId, policyId, now, Result.VERIFIED, OVERRIDE_MESSAGE + " (" + reason.trim() + ")", ctx.actorId(), true);
            try {
                repo.insertVerification(ctx.tenantId(), p.facilityId(), v);
            } catch (DuplicateKeyException e) {
                throw new PatientAccessException(Kind.INVALID, "verification already recorded");
            }
            repo.markVerified(ctx.tenantId(), policyId, Status.ACTIVE, now);
            events.publish(ctx, p.facilityId(), policyId, "patient_access.insurance_policy.verified", "{\"policyId\":\"" + policyId + "\",\"result\":\"verified\",\"override\":true}");
            audit.record(ctx, p.facilityId(), "VERIFY_INSURANCE", policyId, "Verified insurance policy " + policyId);
            return v;
        }).get();
    }

    public InsurancePolicy get(TenantContext ctx, String policyId) {
        requireRole(ctx, PatientService.READ_ROLES);
        return tx.execute(ctx, () -> policy(ctx, policyId));
    }

    public List<InsurancePolicy> listForPatient(TenantContext ctx, String patientId) {
        requireRole(ctx, PatientService.READ_ROLES);
        return tx.execute(ctx, () -> { patient(ctx, patientId); return repo.policiesOfPatient(ctx.tenantId(), patientId); });
    }

    public Paged<InsurancePolicy> listForPatient(TenantContext ctx, String patientId, String cursor, int limit) {
        requireRole(ctx, PatientService.READ_ROLES);
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> { patient(ctx, patientId); return repo.policiesOfPatient(ctx.tenantId(), patientId, cursor, l); });
    }

    /** Facility-wide (tenant-wide when facilityId is null) bounded keyset list; role check precedes any read. */
    public Paged<InsurancePolicy> listFacilityWide(TenantContext ctx, String facilityId, String cursor, int limit) {
        requireRole(ctx, PatientService.READ_ROLES);
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> repo.policiesOfFacility(ctx.tenantId(), facilityId, cursor, l));
    }

    public Paged<InsuranceVerification> verifications(TenantContext ctx, String policyId, String cursor, int limit) {
        requireRole(ctx, PatientService.READ_ROLES);
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> { policy(ctx, policyId); return repo.verificationsOfPolicy(ctx.tenantId(), policyId, cursor, l); });
    }

    public List<InsuranceVerification> verifications(TenantContext ctx, String policyId) {
        requireRole(ctx, PatientService.READ_ROLES);
        return tx.execute(ctx, () -> { policy(ctx, policyId); return repo.verificationsOfPolicy(ctx.tenantId(), policyId); });
    }

    /**
     * Verifies a policy. {@code offlineOverrideReason == null} asks the insurer through the port; otherwise a staff member attests
     * the paper certificate. VERIFIED -> policy ACTIVE, DENIED -> SUSPENDED (as in TypeScript); ERROR leaves the policy unchanged.
     */
    public InsuranceVerification verify(TenantContext ctx, String policyId, String offlineOverrideReason) {
        requireRole(ctx, PatientService.WRITE_ROLES);
        boolean override = offlineOverrideReason != null;
        if (override && offlineOverrideReason.isBlank()) throw new PatientAccessException(Kind.INVALID, "override reason is required");
        return tx.execute(ctx, () -> {
            InsurancePolicy p = policy(ctx, policyId);
            Instant now = Instant.now(clock);
            Result result;
            String message;
            if (override) {
                result = Result.VERIFIED;
                message = OVERRIDE_MESSAGE + " (" + offlineOverrideReason.trim() + ")";
            } else {
                InsurerEligibilityPort.Outcome o = eligibility.check(p);
                result = o.result();
                message = o.message();
            }
            InsuranceVerification v = new InsuranceVerification(UUID.randomUUID().toString(), policyId, now, result, message, ctx.actorId(), override);
            repo.insertVerification(ctx.tenantId(), p.facilityId(), v);
            if (result == Result.VERIFIED) repo.markVerified(ctx.tenantId(), policyId, Status.ACTIVE, now);
            else if (result == Result.DENIED) repo.markVerified(ctx.tenantId(), policyId, Status.SUSPENDED, now);
            events.publish(ctx, p.facilityId(), policyId, "patient_access.insurance_policy.verified",
                    "{\"policyId\":\"" + policyId + "\",\"result\":\"" + result.db() + "\",\"override\":" + override + "}");
            audit.record(ctx, p.facilityId(), "VERIFY_INSURANCE", policyId, "Verified insurance policy " + policyId);
            return v;
        });
    }

    private Patient patient(TenantContext ctx, String patientId) {
        Patient p = patients.find(ctx.tenantId(), patientId, false)
                .orElseThrow(() -> new PatientAccessException(Kind.NOT_FOUND, "patient not found"));
        if (!ctx.canAccessFacility(p.facilityId())) throw new PatientAccessException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return p;
    }

    private InsurancePolicy policy(TenantContext ctx, String id) {
        InsurancePolicy p = repo.findPolicy(ctx.tenantId(), id).orElseThrow(() -> new PatientAccessException(Kind.NOT_FOUND, "policy not found"));
        if (!ctx.canAccessFacility(p.facilityId())) throw new PatientAccessException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return p;
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new PatientAccessException(Kind.FORBIDDEN, "role not permitted");
    }
}
