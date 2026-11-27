package com.opeshealth.patient_access.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.patient_access.application.PatientRepository.Page;
import com.opeshealth.patient_access.application.PatientRepository.Query;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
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
    /** Tenant audit trail (D250); wired by the module configuration, {@link AuditRecorder#NONE} only where a test builds the service by hand. */
    private AuditRecorder audit = AuditRecorder.NONE;

    /** Wires the audit trail (D250). Returns this service. */
    public PatientService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }


    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    /** Cross-module summary: the read roles plus the internal {@code system} identity of the workflow consumers (a JWT can never carry it: unknown roles are dropped). */
    public static final Set<String> SUMMARY_ROLES = Set.of("admin", "clinician", "saas_admin", "system", "triage_nurse", "ward_nurse", "pharmacist", "pharmacy_assistant", "cashier");   // pharmacy audit: + cashier (an invoice names its patient); D760: the desk roles that check in / dispense need the narrow patient summary (no patient route is opened)
    public static final Set<String> WRITE_ROLES = Set.of("admin", "clinician");
    /** Nurse audit (X5): the triage nurse finds a patient (GET /patients, GET /patients/{id}) and registers a walk-in at triage (POST /patients); update, archive and merge stay WRITE_ROLES. */
    /** Pharmacy audit (X2): the pharmacist (allergies at the counter, a dispensing record) and the cashier (a bill) find a patient too, read only. */
    public static final Set<String> DIRECTORY_READ_ROLES = Set.of("admin", "clinician", "saas_admin", "triage_nurse", "pharmacist", "cashier");
    public static final Set<String> REGISTER_ROLES = Set.of("admin", "clinician", "triage_nurse");
    static final String COUNTER = "clinic_number";

    /** Event sink inside the same transaction (platform outbox). */
    public interface Events { void publish(TenantContext ctx, String facilityId, String aggregateId, String type, String payloadJson); }

    private final TenantScopedTransactions tx;
    private final PatientRepository repo;
    private final Events events;
    private final ClinicNumberFormat numbers;
    private final Clock clock;

    private final IdempotencyStore idempotency;

    public PatientService(TenantScopedTransactions tx, PatientRepository repo, Events events, ClinicNumberFormat numbers, Clock clock) {
        this(tx, repo, events, numbers, clock, null);
    }

    public PatientService(TenantScopedTransactions tx, PatientRepository repo, Events events, ClinicNumberFormat numbers, Clock clock,
                          IdempotencyStore idempotency) {
        this.idempotency = idempotency;
        this.tx = tx;
        this.repo = repo;
        this.events = events;
        this.numbers = numbers;
        this.clock = clock;
    }

    /** Registers a patient. {@code draft} carries everything except id, clinic number, version and registeredAt. */
    public Patient register(TenantContext ctx, String facilityId, Patient draft) {
        return register(ctx, facilityId, draft, null);
    }

    /** Same, with an Idempotency-Key: a retry with the same key and body returns the original patient; the same key with a different body is a conflict. */
    public Patient register(TenantContext ctx, String facilityId, Patient draft, String idempotencyKey) {
        requireRole(ctx, REGISTER_ROLES);
        requireFacility(ctx, facilityId);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyStore.sha256(facilityId + "|" + draft);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) {
                        throw new PatientAccessException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    }
                    return load(ctx, prior.get().resultId(), true);
                }
            }
            PatientRepository.Numbering cfg = repo.findNumbering(ctx.tenantId(), facilityId)
                    .orElse(new PatientRepository.Numbering(numbers.prefix(), numbers.start()));
            long n = repo.nextCounter(ctx.tenantId(), facilityId, COUNTER, cfg.start());
            Patient p = new Patient(UUID.randomUUID().toString(), facilityId, new ClinicNumberFormat(cfg.prefix(), cfg.start(), clock).format(n), draft.nationalHealthId(),
                    draft.fullName(), draft.ageYears(), draft.gender(), draft.phone(), draft.village(), draft.region(),
                    draft.healthDistrict(), draft.coordinates(), draft.emergencyContact(), draft.knownAllergies(),
                    draft.chronicConditions(), draft.preferredLanguage(), Instant.now(clock), 1);
            repo.insert(ctx.tenantId(), p, ctx.actorId());
            events.publish(ctx, facilityId, p.id(), "patient_access.patient.registered", "{\"patientId\":\"" + p.id() + "\"}");
            audit.record(ctx, facilityId, "CREATE_PATIENT", p.id(), "Registered patient " + p.id());
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, p.id());
            return p;
        });
    }

    public static final Set<String> ADMIN_ROLES = Set.of("admin");
    private static final java.util.regex.Pattern PREFIX = java.util.regex.Pattern.compile("[A-Z0-9]{1,10}");

    /** Admin only. Sets the clinic-number prefix (default MC) for a facility ('' / null = tenant default). The start value can only
     * change before the first number of that facility has been issued. Existing patient numbers are never rewritten by this. */
    public PatientRepository.Numbering updateNumbering(TenantContext ctx, String facilityId, String prefix, Long start) {
        requireRole(ctx, ADMIN_ROLES);
        if (facilityId != null && !facilityId.isEmpty()) requireFacility(ctx, facilityId);
        if (prefix == null || !PREFIX.matcher(prefix).matches()) {
            throw new PatientAccessException(Kind.INVALID, "prefix must be 1-10 characters A-Z or 0-9");
        }
        return tx.execute(ctx, () -> {
            PatientRepository.Numbering cur = repo.findNumbering(ctx.tenantId(), facilityId)
                    .orElse(new PatientRepository.Numbering(numbers.prefix(), numbers.start()));
            long newStart = start == null ? cur.start() : start;
            if (newStart < 0) throw new PatientAccessException(Kind.INVALID, "start must be >= 0");
            if (newStart != cur.start() && repo.counterExists(ctx.tenantId(), facilityId, COUNTER)) {
                throw new PatientAccessException(Kind.INVALID, "start value cannot change after numbers have been issued");
            }
            repo.upsertNumbering(ctx.tenantId(), facilityId, prefix, newStart, ctx.actorId());
            events.publish(ctx, facilityId, "numbering", "patient_access.numbering.updated",
                    "{\"prefix\":\"" + prefix + "\",\"start\":" + newStart + "}");
            return new PatientRepository.Numbering(prefix, newStart);
        });
    }

    /** Admin only. Replaces a patient's clinic number. Must start with the facility's current prefix + '-', be unique per facility,
     * and carries a mandatory reason; the old number is kept in clinic_number_history and an event is published. */
    public Patient changeClinicNumber(TenantContext ctx, String id, long ifMatchVersion, String newNumber, String reason) {
        requireRole(ctx, ADMIN_ROLES);
        if (reason == null || reason.isBlank()) throw new PatientAccessException(Kind.INVALID, "reason is required");
        return tx.execute(ctx, () -> {
            Patient cur = load(ctx, id, false);
            String prefix = repo.findNumbering(ctx.tenantId(), cur.facilityId()).orElse(new PatientRepository.Numbering(numbers.prefix(), numbers.start())).prefix();
            String n = newNumber == null ? "" : newNumber.trim();
            if (!n.startsWith(prefix + "-") || n.length() <= prefix.length() + 1 || n.length() > 40 || !n.matches("[A-Za-z0-9-]+")) {
                throw new PatientAccessException(Kind.INVALID, "clinic number must start with '" + prefix + "-' and contain only letters, digits and '-'");
            }
            if (n.equals(cur.clinicNumber())) throw new PatientAccessException(Kind.INVALID, "clinic number unchanged");
            try {
                if (!repo.updateClinicNumber(ctx.tenantId(), id, n, ifMatchVersion)) {
                    throw new PatientAccessException(Kind.VERSION_CONFLICT, "version mismatch");
                }
            } catch (org.springframework.dao.DuplicateKeyException e) {
                throw new PatientAccessException(Kind.INVALID, "clinic number already in use");
            }
            repo.addNumberHistory(ctx.tenantId(), cur, n, reason, ctx.actorId());
            events.publish(ctx, cur.facilityId(), id, "patient_access.patient.clinic_number_changed",
                    "{\"patientId\":\"" + id + "\",\"old\":\"" + cur.clinicNumber() + "\",\"new\":\"" + n + "\"}");
            return repo.find(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    private static final java.util.regex.Pattern CLIENT_ID = java.util.regex.Pattern.compile("[A-Za-z0-9_-]{1,120}");

    /**
     * Offline sync: creates or updates a patient under a CLIENT-supplied id (devices create ids offline). The clinic number is always
     * server-assigned (a client-sent number is ignored) so offline devices can never collide. Runs in the caller's transaction.
     * Archived patients cannot be changed by sync. Facility and role are enforced like every other call. JOINS the caller's transaction
     * (it never opens its own): a rejection must not mark the batch transaction rollback-only.
     */
    public Patient syncUpsert(TenantContext ctx, String id, String facilityId, Patient draft) {
        requireRole(ctx, WRITE_ROLES);
        if (id == null || !CLIENT_ID.matcher(id).matches()) throw new PatientAccessException(Kind.INVALID, "invalid patient id");
        requireFacility(ctx, facilityId);
        return ((java.util.function.Supplier<Patient>) () -> {
            var existing = repo.find(ctx.tenantId(), id, true);
            if (existing.isPresent()) {
                Patient cur = existing.get();
                if (repo.isArchived(ctx.tenantId(), id)) throw new PatientAccessException(Kind.INVALID, "patient is archived");
                if (!java.util.Objects.equals(cur.facilityId(), facilityId)) throw new PatientAccessException(Kind.INVALID, "patient facility cannot change");
                requireFacility(ctx, cur.facilityId());
                Patient next = new Patient(cur.id(), cur.facilityId(), cur.clinicNumber(), draft.nationalHealthId(), draft.fullName(), draft.ageYears(),
                        draft.gender(), draft.phone(), draft.village(), draft.region(), draft.healthDistrict(), draft.coordinates(), draft.emergencyContact(),
                        draft.knownAllergies(), draft.chronicConditions(), draft.preferredLanguage(), cur.registeredAt(), cur.version() + 1);
                if (!repo.update(ctx.tenantId(), next, cur.version())) throw new PatientAccessException(Kind.VERSION_CONFLICT, "version mismatch");
                events.publish(ctx, cur.facilityId(), id, "patient_access.patient.updated", "{\"patientId\":\"" + id + "\"}");
                return next;
            }
            PatientRepository.Numbering cfg = repo.findNumbering(ctx.tenantId(), facilityId).orElse(new PatientRepository.Numbering(numbers.prefix(), numbers.start()));
            long n = repo.nextCounter(ctx.tenantId(), facilityId, COUNTER, cfg.start());
            Patient p = new Patient(id, facilityId, new ClinicNumberFormat(cfg.prefix(), cfg.start(), clock).format(n), draft.nationalHealthId(), draft.fullName(),
                    draft.ageYears(), draft.gender(), draft.phone(), draft.village(), draft.region(), draft.healthDistrict(), draft.coordinates(), draft.emergencyContact(),
                    draft.knownAllergies(), draft.chronicConditions(), draft.preferredLanguage(), Instant.now(clock), 1);
            repo.insert(ctx.tenantId(), p, ctx.actorId());
            events.publish(ctx, facilityId, id, "patient_access.patient.registered", "{\"patientId\":\"" + id + "\"}");
            audit.record(ctx, facilityId, "CREATE_PATIENT", id, "Registered patient " + id);
            return p;
        }).get();
    }

    /** Offline sync delete: never a hard delete; the record is archived with a fixed, auditable reason (D20). Idempotent for archived patients. */
    public void syncArchive(TenantContext ctx, String id) {
        requireRole(ctx, WRITE_ROLES);
        ((java.util.function.Supplier<Object>) () -> {
            var existing = repo.find(ctx.tenantId(), id, true);
            if (existing.isEmpty()) throw new PatientAccessException(Kind.NOT_FOUND, "patient not found");
            requireFacility(ctx, existing.get().facilityId());
            if (!repo.isArchived(ctx.tenantId(), id)) {
                repo.archive(ctx.tenantId(), id, ctx.actorId(), "deleted on an offline device (synced)", Instant.now(clock));
                events.publish(ctx, existing.get().facilityId(), id, "patient_access.patient.archived", "{\"patientId\":\"" + id + "\"}");
                audit.record(ctx, existing.get().facilityId(), "DELETE_PATIENT", id, "Archived patient " + id + " (deleted on an offline device)");
            }
            return null;
        }).get();
    }

    /**
     * Cross-module API: a summary of an (unarchived) patient the caller may see. Runs in the caller's transaction when there is one
     * (outpatient_clinical records snapshot name and clinic number from it). Role and facility are enforced like every other read.
     */
    public java.util.Optional<PatientSummary> summary(TenantContext ctx, String patientId) {
        requireRole(ctx, SUMMARY_ROLES);
        return tx.execute(ctx, () -> repo.find(ctx.tenantId(), patientId, false).map(p -> {
            requireFacility(ctx, p.facilityId());
            return new PatientSummary(p.id(), p.facilityId(), p.clinicNumber(), p.fullName(), p.ageYears(), p.gender().db(), p.phone(), p.preferredLanguage() == null ? null : p.preferredLanguage().db());
        }));
    }

    /**
     * Same contract as {@link #summary} but NON-transactional: it never opens (or joins through a template) a transaction of its own, so a
     * rejection thrown here cannot mark the caller's transaction rollback-only. Use it ONLY from code already running inside a tenant-bound
     * transaction (offline sync batches, where a refused change must not abort the other changes). Role and facility are still enforced.
     */
    public java.util.Optional<PatientSummary> summaryJoined(TenantContext ctx, String patientId) {
        requireRole(ctx, SUMMARY_ROLES);
        return repo.find(ctx.tenantId(), patientId, false).map(p -> {
            requireFacility(ctx, p.facilityId());
            return new PatientSummary(p.id(), p.facilityId(), p.clinicNumber(), p.fullName(), p.ageYears(), p.gender().db(), p.phone(), p.preferredLanguage() == null ? null : p.preferredLanguage().db());
        });
    }

    /** D592: the demographics a FHIR Patient resource needs; same roles and facility rule as {@link #summaryJoined}; joins the caller's transaction. */
    public java.util.Optional<PatientDemographics> demographicsJoined(TenantContext ctx, String patientId) {
        requireRole(ctx, SUMMARY_ROLES);
        return repo.find(ctx.tenantId(), patientId, false).map(p -> {
            requireFacility(ctx, p.facilityId());
            return new PatientDemographics(p.id(), p.facilityId(), p.clinicNumber(), p.nationalHealthId(), p.fullName(), p.ageYears(), p.gender().db(), p.phone(), p.village(),
                    p.region(), p.healthDistrict());
        });
    }

    /** Roles that may read the cohort feed of the de-identified research export (additive: the patient read roles plus the research officer). */
    public static final Set<String> COHORT_ROLES = Set.of("admin", "clinician", "saas_admin", "research_officer");

    /**
     * Cross-module API for research_ctms: the unarchived patients of the given facilities (every facility must be accessible to the caller), oldest page first. The caller is responsible for de-identifying them
     * before anything leaves; nothing is persisted here. Bounded to {@code maxRows}: a larger cohort is refused rather than silently truncated.
     */
    public List<PatientCohortRow> cohortForResearch(TenantContext ctx, Set<String> facilityIds, int maxRows) {
        requireRole(ctx, COHORT_ROLES);
        for (String f : facilityIds) requireFacility(ctx, f);
        return tx.execute(ctx, () -> {
            List<PatientCohortRow> out = new java.util.ArrayList<>();
            String cursor = null;
            do {
                PatientRepository.Page page = repo.list(ctx.tenantId(), new Query("", PatientRepository.AgeBracket.ALL, false, facilityIds), cursor, 200);
                for (Patient p : page.items()) {
                    if (out.size() >= maxRows) throw new PatientAccessException(Kind.INVALID, "the cohort exceeds " + maxRows + " patients");
                    out.add(new PatientCohortRow(p.id(), p.facilityId(), p.clinicNumber(), p.nationalHealthId(), p.fullName(), p.ageYears(), p.gender().db(), p.phone(), p.village(), p.region(), p.healthDistrict(),
                            p.emergencyContact(), p.knownAllergies(), p.chronicConditions(), p.registeredAt()));
                }
                cursor = page.nextCursor();
            } while (cursor != null);
            return out;
        });
    }

    public PatientRepository.Numbering getNumbering(TenantContext ctx, String facilityId) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.findNumbering(ctx.tenantId(), facilityId)
                .orElse(new PatientRepository.Numbering(numbers.prefix(), numbers.start())));
    }

    public Patient get(TenantContext ctx, String id) {
        requireRole(ctx, DIRECTORY_READ_ROLES);
        return tx.execute(ctx, () -> load(ctx, id, false));
    }

    public Page list(TenantContext ctx, String text, PatientRepository.AgeBracket bracket, boolean includeArchived, String cursor, int limit) {
        requireRole(ctx, DIRECTORY_READ_ROLES);
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(),
                new Query(text == null ? "" : text.trim(), bracket == null ? PatientRepository.AgeBracket.ALL : bracket, includeArchived,
                        ctx.allowedFacilityIds()), cursor, l));
    }

    /** Patient counts per age bracket (TS getAgeBracketStats, E:1379): the directory header numbers, over the caller's facility scope. */
    public PatientRepository.AgeBracketStats ageBracketStats(TenantContext ctx, boolean includeArchived) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.ageBracketStats(ctx.tenantId(), ctx.allowedFacilityIds(), includeArchived));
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
            audit.record(ctx, cur.facilityId(), "DELETE_PATIENT", id, "Archived patient " + id);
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
