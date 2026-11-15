package com.opeshealth.specialties.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.SpecialtiesRepository.Page;
import com.opeshealth.specialties.domain.Programs.*;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Enrols patients in the antenatal and HIV/ART programmes (create + read only; D38). Roles are placeholders: enrol = clinician; read = admin|clinician (+saas_admin for pregnancy, NOT for HIV data). */
public class ProgramsService {
    /** Tenant audit trail (D250); wired by the module configuration, {@link AuditRecorder#NONE} only where a test builds the service by hand. */
    private AuditRecorder audit = AuditRecorder.NONE;

    /** Wires the audit trail (D250). Returns this service. */
    public ProgramsService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    public static final Set<String> ENROL_ROLES = Set.of("clinician");
    public static final Set<String> PREGNANCY_READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> HIV_READ_ROLES = Set.of("admin", "clinician");

    public record PregnancyInput(String patientId, LocalDate expectedDeliveryDate, int gravidity, int parity, PregnancyStatus status, List<String> riskFactors) {}
    public record HivInput(String patientId, LocalDate enrollmentDate, LocalDate artStartDate, String regimen, Long latestViralLoad, Long latestCd4, HivStatus status) {}

    private final TenantScopedTransactions tx;
    private final SpecialtiesRepository repo;
    private final PatientDirectory patients;
    private final SpecialtiesEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public ProgramsService(TenantScopedTransactions tx, SpecialtiesRepository repo, PatientDirectory patients, SpecialtiesEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public Pregnancy enrollPregnancy(TenantContext ctx, PregnancyInput in, String idempotencyKey) {
        requireRole(ctx, ENROL_ROLES);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("pregnancy|" + in);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new SpecialtiesException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.findPregnancy(ctx.tenantId(), prior.get().resultId()).orElseThrow(); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access
                }
            }
            PatientSummary pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "patient not found"));
            Pregnancy p;
            try {
                p = new Pregnancy(UUID.randomUUID().toString(), pt.facilityId(), pt.id(), in.expectedDeliveryDate(), in.gravidity(), in.parity(), in.status(), in.riskFactors(), ctx.actorId(), now(), 1);
            } catch (ProgramValidationException e) {
                throw new SpecialtiesException(Kind.INVALID, e.getMessage());
            }
            repo.insertPregnancy(ctx.tenantId(), p);
            events.publish(ctx, p.facilityId(), p.id(), "pregnancy_record", "specialties.pregnancy.enrolled", "{\"pregnancyId\":\"" + p.id() + "\",\"patientId\":\"" + pt.id() + "\"}");
            audit.record(ctx, p.facilityId(), "CREATE_ENCOUNTER", p.id(), "Enrolled patient in ANC programme, record " + p.id());
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, p.id());
            return p;
        });
    }

    public Pregnancy getPregnancy(TenantContext ctx, String id) {
        requireRole(ctx, PREGNANCY_READ_ROLES);
        return tx.execute(ctx, () -> {
            Pregnancy p = repo.findPregnancy(ctx.tenantId(), id).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "pregnancy record not found"));
            requireFacility(ctx, p.facilityId());
            return p;
        });
    }

    public Page<Pregnancy> pregnancies(TenantContext ctx, String patientId, PregnancyStatus status, String cursor, int limit) {
        requireRole(ctx, PREGNANCY_READ_ROLES);
        return tx.execute(ctx, () -> repo.pregnancies(ctx.tenantId(), patientId, status, ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    public Hiv enrollHiv(TenantContext ctx, HivInput in, String idempotencyKey) {
        requireRole(ctx, ENROL_ROLES);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("hiv|" + in);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new SpecialtiesException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.findHiv(ctx.tenantId(), prior.get().resultId()).orElseThrow(); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access
                }
            }
            PatientSummary pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "patient not found"));
            Hiv h;
            try {
                h = new Hiv(UUID.randomUUID().toString(), pt.facilityId(), pt.id(), in.enrollmentDate(), in.artStartDate(), in.regimen(), in.latestViralLoad(), in.latestCd4(), in.status(), ctx.actorId(), now(), 1);
            } catch (ProgramValidationException e) {
                throw new SpecialtiesException(Kind.INVALID, e.getMessage());
            }
            repo.insertHiv(ctx.tenantId(), h);
            // the event carries ids only: no clinical values or status of an HIV record leave the module
            events.publish(ctx, h.facilityId(), h.id(), "hiv_program_record", "specialties.hiv_program.enrolled", "{\"recordId\":\"" + h.id() + "\",\"patientId\":\"" + pt.id() + "\"}");
            audit.record(ctx, h.facilityId(), "CREATE_ENCOUNTER", h.id(), "Enrolled patient in HIV/ART programme, record " + h.id());
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, h.id());
            return h;
        });
    }

    public Hiv getHiv(TenantContext ctx, String id) {
        requireRole(ctx, HIV_READ_ROLES);
        return tx.execute(ctx, () -> {
            Hiv h = repo.findHiv(ctx.tenantId(), id).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "HIV programme record not found"));
            requireFacility(ctx, h.facilityId());
            return h;
        });
    }

    public Page<Hiv> hivRecords(TenantContext ctx, String patientId, HivStatus status, String cursor, int limit) {
        requireRole(ctx, HIV_READ_ROLES);
        return tx.execute(ctx, () -> repo.hivRecords(ctx.tenantId(), patientId, status, ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new SpecialtiesException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new SpecialtiesException(Kind.FORBIDDEN, "role not permitted");
    }
}
