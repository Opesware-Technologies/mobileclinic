package com.opeshealth.patient_access.application;

import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.patient_access.application.PatientRepository.Page;
import com.opeshealth.patient_access.application.PatientRepository.Query;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Application service for the patient aggregate. Authorisation (role + facility) is enforced here on every call; tenant
 * isolation is enforced by PostgreSQL RLS. Every change publishes a domain event through the transactional outbox.
 *
 * <p>Role mapping is a configurable placeholder (docs/CLINICAL_REVIEW_TODO.md): read = admin|clinician|saas_admin,
 * write = admin|clinician. Finer roles (receptionist, registrar...) arrive with the Part 11 RBAC work.
 */
public class PatientService {

    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> WRITE_ROLES = Set.of("admin", "clinician");
    static final String COUNTER = "clinic_number";

    /** Event sink inside the same transaction (platform outbox). */
    public interface Events { void publish(TenantContext ctx, String facilityId, String aggregateId, String type, String payloadJson); }

    private final TenantScopedTransactions tx;
    private final PatientRepository repo;
    private final Events events;
    private final ClinicNumberFormat numbers;
    private final Clock clock;

    public PatientService(TenantScopedTransactions tx, PatientRepository repo, Events events, ClinicNumberFormat numbers, Clock clock) {
        this.tx = tx;
        this.repo = repo;
        this.events = events;
        this.numbers = numbers;
        this.clock = clock;
    }

    /** Registers a patient. {@code draft} carries everything except id, clinic number, version and registeredAt. */
    public Patient register(TenantContext ctx, String facilityId, Patient draft) {
        requireRole(ctx, WRITE_ROLES);
        requireFacility(ctx, facilityId);
        return tx.execute(ctx, () -> {
            long n = repo.nextCounter(ctx.tenantId(), facilityId, COUNTER, numbers.start());
            Patient p = new Patient(UUID.randomUUID().toString(), facilityId, numbers.format(n), draft.nationalHealthId(),
                    draft.fullName(), draft.ageYears(), draft.gender(), draft.phone(), draft.village(), draft.region(),
                    draft.healthDistrict(), draft.coordinates(), draft.emergencyContact(), draft.knownAllergies(),
                    draft.chronicConditions(), draft.preferredLanguage(), Instant.now(clock), 1);
            repo.insert(ctx.tenantId(), p, ctx.actorId());
            events.publish(ctx, facilityId, p.id(), "patient_access.patient.registered", "{\"patientId\":\"" + p.id() + "\"}");
            return p;
        });
    }

    public Patient get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> load(ctx, id, false));
    }

    public Page list(TenantContext ctx, String text, PatientRepository.AgeBracket bracket, boolean includeArchived, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(),
                new Query(text == null ? "" : text.trim(), bracket == null ? PatientRepository.AgeBracket.ALL : bracket, includeArchived,
                        ctx.allowedFacilityIds()), cursor, l));
    }

    /** Replaces demographics. id, clinic number, facility and registration time are immutable. */
    public Patient update(TenantContext ctx, String id, long ifMatchVersion, Patient changes) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            Patient cur = load(ctx, id, false);
            Patient next = new Patient(cur.id(), cur.facilityId(), cur.clinicNumber(), changes.nationalHealthId(), changes.fullName(),
                    changes.ageYears(), changes.gender(), changes.phone(), changes.village(), changes.region(), changes.healthDistrict(),
                    changes.coordinates(), changes.emergencyContact(), changes.knownAllergies(), changes.chronicConditions(),
                    changes.preferredLanguage(), cur.registeredAt(), ifMatchVersion + 1);
            if (!repo.update(ctx.tenantId(), next, ifMatchVersion)) {
                throw new PatientAccessException(Kind.VERSION_CONFLICT, "version mismatch");
            }
            events.publish(ctx, cur.facilityId(), id, "patient_access.patient.updated", "{\"patientId\":\"" + id + "\"}");
            return next;
        });
    }

    /** Replaces the legacy hard delete (E:1416). Archived patients stay in the database with actor, time and reason. */
    public void archive(TenantContext ctx, String id, String reason) {
        requireRole(ctx, WRITE_ROLES);
        if (reason == null || reason.isBlank()) throw new PatientAccessException(Kind.INVALID, "archive reason is required");
        tx.execute(ctx, () -> {
            Patient cur = load(ctx, id, false);
            repo.archive(ctx.tenantId(), id, ctx.actorId(), reason, Instant.now(clock));
            events.publish(ctx, cur.facilityId(), id, "patient_access.patient.archived", "{\"patientId\":\"" + id + "\"}");
            return null;
        });
    }

    private Patient load(TenantContext ctx, String id, boolean includeArchived) {
        Patient p = repo.find(ctx.tenantId(), id, includeArchived)
                .orElseThrow(() -> new PatientAccessException(Kind.NOT_FOUND, "patient not found"));
        requireFacility(ctx, p.facilityId());
        return p;
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new PatientAccessException(Kind.FORBIDDEN, "role not permitted");
    }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new PatientAccessException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }
}
