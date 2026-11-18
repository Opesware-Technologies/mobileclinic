package com.opeshealth.specialties.application;

import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.SpecialtiesRepository.Page;
import com.opeshealth.specialties.domain.Programs.ProgramValidationException;
import com.opeshealth.specialties.domain.TbDots;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

/**
 * Enrols patients in the TB DOTS programme (create + read only, as the TypeScript; D480). Roles are placeholders like the HIV programme: enrol = clinician;
 * read = admin|clinician. The TypeScript wrote NO audit entry for a TB enrolment, so none is invented; the import writes a migration run report instead.
 * Defaults ported from the TypeScript: enrolment date = today, adherence = 100, status = active.
 */
public class TbDotsService {
    public static final Set<String> ENROL_ROLES = Set.of("clinician");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician");
    /** TypeScript enrol default (handleEnroll: adherencePct: 100). */
    public static final int DEFAULT_ADHERENCE_PCT = 100;
    private com.opeshealth.platform.application.RulePolicies policies = com.opeshealth.platform.application.RulePolicies.LEGACY;

    public TbDotsService withRulePolicies(com.opeshealth.platform.application.RulePolicies policies) { this.policies = java.util.Objects.requireNonNull(policies, "policies"); return this; }

    public record Input(String patientId, LocalDate enrollmentDate, TbDots.Phase phase, TbDots.GeneXpert geneXpert, Integer adherencePct, TbDots.Status status) {}

    private final TenantScopedTransactions tx;
    private final TbDotsRepository repo;
    private final PatientDirectory patients;
    private final SpecialtiesEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public TbDotsService(TenantScopedTransactions tx, TbDotsRepository repo, PatientDirectory patients, SpecialtiesEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    /** Kept for symmetry with the other services; TB enrolment is not audited in the TypeScript (see class comment). */
    public TbDotsService withAudit(AuditRecorder audit) { return this; }

    public TbDots.Record enroll(TenantContext ctx, Input in, String key) {
        requireRole(ctx, ENROL_ROLES);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("tb|" + in);
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new SpecialtiesException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.find(ctx.tenantId(), prior.get().resultId()).orElseThrow(); if (!ctx.canAccessFacility(replayed.facilityId())) throw new SpecialtiesException(Kind.FACILITY_FORBIDDEN, "facility not allowed"); return replayed; }   // D521: replay re-checks facility access
                }
            }
            PatientSummary pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "patient not found"));
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            TbDots.Record r;
            try {
                r = new TbDots.Record(UUID.randomUUID().toString(), pt.facilityId(), pt.id(), in.enrollmentDate() == null ? LocalDate.ofInstant(now, ZoneOffset.UTC) : in.enrollmentDate(), in.phase(), in.geneXpert(),
                        in.adherencePct() == null ? com.opeshealth.platform.application.OperationalDefaultsPolicy.resolve(policies, ctx).params().tbDotsDefaultAdherencePct() : in.adherencePct(), in.status(), ctx.actorId(), now, 1);
            } catch (ProgramValidationException e) {
                throw new SpecialtiesException(Kind.INVALID, e.getMessage());
            }
            repo.insert(ctx.tenantId(), r);
            events.publish(ctx, r.facilityId(), r.id(), "tb_dots_record", "specialties.tb_dots.enrolled", "{\"recordId\":\"" + r.id() + "\",\"patientId\":\"" + pt.id() + "\"}");
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, r.id());
            return r;
        });
    }

    public TbDots.Record get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            TbDots.Record r = repo.find(ctx.tenantId(), id).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "TB DOTS record not found"));
            if (!ctx.canAccessFacility(r.facilityId())) throw new SpecialtiesException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return r;
        });
    }

    public Page<TbDots.Record> list(TenantContext ctx, String patientId, TbDots.Status status, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(), patientId, status, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new SpecialtiesException(Kind.FORBIDDEN, "role not permitted");
    }
}
