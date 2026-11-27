package com.opeshealth.patient_access.application.mobile;

import com.opeshealth.patient_access.application.PatientRepository;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

/**
 * Mobile practitioner app: the patient banner (identity + allergies in one call) and QR wristband issue/lookup. Flag api.mobile_practitioner (checked by the controller).
 * Roles (placeholders, D37): banner and lookup admin|clinician|triage_nurse|pharmacist|lab_technician (the floor roles that must positively identify a patient);
 * issue admin|clinician|triage_nurse. Facility scope as every patient read. Isolation status is NOT recorded anywhere in the platform yet, so the banner says so
 * ({@code isolation = "not_recorded"}) instead of guessing.
 */
public class PatientBannerService {
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "lab_technician");
    public static final Set<String> ISSUE_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse");
    /** Minimum-necessary patient lookup for the floor and desk roles that do not hold the full patient read (D760 desk roles included). */
    public static final Set<String> LOOKUP_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "lab_technician", "radiographer");
    /** Precautions are set and ended by the clinical floor roles (placeholders, D37). */
    public static final Set<String> PRECAUTION_WRITE_ROLES = Set.of("clinician", "triage_nurse", "ward_nurse");
    /** Standard transmission-based categories plus protective isolation. */
    public static final Set<String> PRECAUTION_TYPES = Set.of("contact", "droplet", "airborne", "protective");

    public record Banner(String patientId, String facilityId, String fullName, int ageYears, String sex, String mrn, String nationalHealthId, List<String> allergies,
                         boolean allergiesRecorded, String isolation, List<String> precautions, long version,
                         /** null = not recorded */ String dateOfBirth, boolean dateOfBirthApproximate, EmergencyContactView primaryEmergencyContact) {}
    /** Name, relationship and phone of the primary emergency contact, for clinical staff (null = none recorded). */
    public record EmergencyContactView(String fullName, String relationship, String phone) {}
    /** Port: the patient's recorded date of birth (C-20, second identifier next to the name); empty when only an age is recorded. */
    public interface BirthDates { java.util.Optional<java.time.LocalDate> of(String tenantId, String patientId); }
    public record PrecautionView(String id, String patientId, String facilityId, String type, String note, Instant startedAt, String startedBy, Instant endedAt, String endedBy,
                                 boolean active, long version) {}
    public record WristbandView(String code, String patientId, String facilityId, String issuedBy, Instant issuedAt, boolean active, Instant revokedAt) {}
    public record LookupRow(String patientId, String facilityId, String fullName, int ageYears, String sex, String mrn) {}
    public record LookupPage(List<LookupRow> items, String nextCursor) {}
    public record Lookup(WristbandView wristband, Banner banner) {}

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray();

    private final TenantScopedTransactions tx;
    private final PatientRepository patients;
    private final WristbandRepository wristbands;
    private PrecautionRepository precautions;
    private BirthDates birthDates = (t, id) -> java.util.Optional.empty();
    private EmergencyContactRepository contacts;
    private final PatientService.Events events;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;
    private final Clock clock;

    public PatientBannerService(TenantScopedTransactions tx, PatientRepository patients, WristbandRepository wristbands, PatientService.Events events, IdempotencyKeys idempotency,
                                AuditRecorder audit, Clock clock) {
        this.tx = tx; this.patients = patients; this.wristbands = wristbands; this.events = events; this.idempotency = idempotency;
        this.audit = audit == null ? AuditRecorder.NONE : audit; this.clock = clock;
    }

    /** S-08: lookup bounds. Minimum query length and maximum rows per page (minimum necessary). */
    public static final int LOOKUP_MIN_CHARS = 3, LOOKUP_MAX_ROWS = 20;

    private com.opeshealth.platform.application.PatientReadAudit reads = com.opeshealth.platform.application.PatientReadAudit.NONE;
    private com.opeshealth.platform.application.ratelimit.RateLimiter lookupLimiter;
    private java.time.Duration wristbandTtl;

    /** S-09: sensitive-read audit (banner, scan, precautions, lookup). */
    public PatientBannerService withReadAudit(com.opeshealth.platform.application.PatientReadAudit r) { this.reads = r == null ? com.opeshealth.platform.application.PatientReadAudit.NONE : r; return this; }
    /** S-08: per-user rate limit on the patient lookup (key = tenant + actor). */
    public PatientBannerService withLookupLimiter(com.opeshealth.platform.application.ratelimit.RateLimiter l) { this.lookupLimiter = l; return this; }
    /** S-21: lifetime of a newly issued wristband code (null or zero = no expiry). */
    public PatientBannerService withWristbandTtl(java.time.Duration ttl) { this.wristbandTtl = ttl == null || ttl.isZero() || ttl.isNegative() ? null : ttl; return this; }
    /** Wires date of birth and emergency contacts into the banner. Returns this service. */
    public PatientBannerService withEmergencyContacts(EmergencyContactRepository repo) { this.contacts = repo; return this; }

    /** Wires the precaution record (banner isolation status). Returns this service. */
    public PatientBannerService withPrecautions(PrecautionRepository repo) { this.precautions = repo; return this; }

    /** Wires the date-of-birth read (banner second identifier). Returns this service. */
    public PatientBannerService withBirthDates(BirthDates b) { this.birthDates = java.util.Objects.requireNonNull(b); return this; }

    public void authorizeRead(TenantContext ctx) { requireRole(ctx, READ_ROLES); }
    public void authorizeLookup(TenantContext ctx) { requireRole(ctx, LOOKUP_ROLES); }
    public void authorizeIssue(TenantContext ctx) { requireRole(ctx, ISSUE_ROLES); }

    public Banner banner(TenantContext ctx, String patientId) {
        requireRole(ctx, READ_ROLES);
        Banner b = tx.execute(ctx, () -> bannerOf(ctx, load(ctx, patientId)));
        reads.record(ctx, com.opeshealth.platform.application.PatientReadAudit.Read.view("patient_banner", b.patientId(), b.facilityId(), "care"));
        return b;
    }

    /**
     * Search by name / clinic number / phone text (the patient list's own matching), at least {@value #LOOKUP_MIN_CHARS} characters, at most
     * {@value #LOOKUP_MAX_ROWS} rows per page; identity fields only, facility-scoped, unarchived. Rate limited per user (429) and audited (query hash + row count).
     */
    public LookupPage search(TenantContext ctx, String q, String cursor, int limit) {
        requireRole(ctx, LOOKUP_ROLES);
        if (lookupLimiter != null) lookupLimiter.acquireOrThrow(ctx.tenantId() + "|" + ctx.actorId());   // after the role check, before validation (probes count too)
        String text = q == null ? "" : q.trim();
        if (text.length() < LOOKUP_MIN_CHARS || text.length() > 100) throw new Failure(Kind.INVALID, "q must be " + LOOKUP_MIN_CHARS + "-100 characters");
        int l = Math.max(1, Math.min(limit, LOOKUP_MAX_ROWS));
        if (cursor != null && !cursor.isBlank()) {
            try {
                String[] c = new String(java.util.Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
                Instant.parse(c[0]);
                if (c.length != 2) throw new IllegalArgumentException();
            } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "invalid cursor"); }
        }
        LookupPage out = tx.execute(ctx, () -> {
            var page = patients.list(ctx.tenantId(), new PatientRepository.Query(text, PatientRepository.AgeBracket.ALL, false, ctx.allowedFacilityIds()), cursor, l);
            return new LookupPage(page.items().stream().map(p -> new LookupRow(p.id(), p.facilityId(), p.fullName(), p.ageYears(), p.gender().db(), p.clinicNumber())).toList(), page.nextCursor());
        });
        // the query text is identifying: only its hash is kept (tenant-salted), with the row count
        String qh = IdempotencyKeys.sha256("lookup|" + ctx.tenantId() + "|" + text.toLowerCase(java.util.Locale.ROOT));
        reads.record(ctx, new com.opeshealth.platform.application.PatientReadAudit.Read("patient_lookup", qh, null, null, "list", "care", out.items().size()));
        return out;
    }

    public Lookup lookup(TenantContext ctx, String code) {
        requireRole(ctx, READ_ROLES);
        if (code == null || !code.matches("^WB-[A-Z2-7]{26}$")) throw new Failure(Kind.NOT_FOUND, "wristband not found");
        Instant now = Instant.now(clock);
        Lookup out = tx.execute(ctx, () -> {
            var w = wristbands.find(ctx.tenantId(), code).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "wristband not found"));
            // S-21: a code of a facility the caller cannot see, or an expired code, answers exactly like an unknown one (no state oracle)
            if (!ctx.canAccessFacility(w.facilityId()) || w.expired(now)) throw new Failure(Kind.NOT_FOUND, "wristband not found");
            if (!w.active()) throw new Failure(Kind.STATE_CONFLICT, "wristband revoked: a newer wristband was issued or the patient was discharged");
            return new Lookup(view(w), bannerOf(ctx, load(ctx, w.patientId())));
        });
        reads.record(ctx, com.opeshealth.platform.application.PatientReadAudit.Read.view("wristband_scan", out.banner().patientId(), out.banner().facilityId(), "care"));
        return out;
    }

    /** Issues a new code and revokes the previous one in the same transaction. Idempotency-Key required (checked by the caller after the role check). */
    public WristbandView issue(TenantContext ctx, String patientId, String idempotencyKey) {
        requireRole(ctx, ISSUE_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        String hash = IdempotencyKeys.sha256("wristband|" + patientId);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                var w = wristbands.find(ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                if (!ctx.canAccessFacility(w.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                return view(w);
            }
            Patient p = load(ctx, patientId);
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            int revoked = wristbands.revokeActive(ctx.tenantId(), p.id(), ctx.actorId(), now);
            var w = new WristbandRepository.Wristband(newCode(), p.id(), p.facilityId(), ctx.actorId(), now, null, null, wristbandTtl == null ? null : now.plus(wristbandTtl));
            wristbands.insert(ctx.tenantId(), w);
            // ids only: the code is a lookup key, not PHI, but it is still kept out of the event and the audit details
            events.publish(ctx, p.facilityId(), p.id(), "patient_access.wristband.issued", "{\"patientId\":\"" + p.id() + "\",\"revokedPrevious\":" + (revoked > 0) + "}");
            audit.record(ctx, p.facilityId(), "UPDATE_PATIENT", p.id(), "Patient wristband issued" + (revoked > 0 ? " (previous wristband revoked)" : ""));
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, w.code());
            return view(w);
        });
    }

    private Patient load(TenantContext ctx, String id) {
        if (id == null || id.isBlank() || id.length() > 120) throw new Failure(Kind.NOT_FOUND, "patient not found");
        Patient p = patients.find(ctx.tenantId(), id, false).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
        if (!ctx.canAccessFacility(p.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return p;
    }

    private Banner bannerOf(TenantContext ctx, Patient p) {
        List<String> allergies = p.knownAllergies() == null ? List.of() : List.copyOf(p.knownAllergies());
        var dob = contacts == null ? null : contacts.dateOfBirth(ctx.tenantId(), p.id()).orElse(null);
        var ec = contacts == null ? null : PatientDetailsService.primary(contacts.active(ctx.tenantId(), p.id()));
        List<String> active = precautions == null ? List.of()
                : precautions.forPatient(ctx.tenantId(), p.id(), true).stream().map(PrecautionRepository.Precaution::type).distinct().sorted().toList();
        return new Banner(p.id(), p.facilityId(), p.fullName(), p.ageYears(), p.gender().db(), p.clinicNumber(), p.nationalHealthId(), allergies, !allergies.isEmpty(),
                active.isEmpty() ? "none_recorded" : "active", active, p.version(),
                dob != null ? dob.date().toString() : birthDates.of(ctx.tenantId(), p.id()).map(java.time.LocalDate::toString).orElse(null), dob != null && dob.approximate(),
                ec == null ? null : new EmergencyContactView(ec.fullName(), ec.relationship(), ec.phone()));
    }

    // ---- precautions -----------------------------------------------------------------------------------------------------------
    public void authorizePrecautionWrite(TenantContext ctx) { requireRole(ctx, PRECAUTION_WRITE_ROLES); }

    public List<PrecautionView> precautions(TenantContext ctx, String patientId) {
        requireRole(ctx, READ_ROLES);
        Patient[] seen = new Patient[1];
        List<PrecautionView> out = tx.execute(ctx, () -> { seen[0] = load(ctx, patientId); return precautionRepo().forPatient(ctx.tenantId(), seen[0].id(), false).stream().map(PatientBannerService::view).toList(); });
        reads.record(ctx, com.opeshealth.platform.application.PatientReadAudit.Read.view("patient_precautions", seen[0].id(), seen[0].facilityId(), "care"));
        return out;
    }

    /** Actor of the automatic wristband revocation on discharge. */
    public static final String DISCHARGE_ACTOR = "system:discharge";

    /**
     * S-21: revokes the patient's active wristband when the patient is discharged (called by {@link WristbandDischargeJob} with a system context,
     * inside the job's tenant transaction). Audited; returns how many codes were revoked.
     */
    public int revokeOnDischargeJoined(TenantContext ctx, String patientId, Instant dischargedAt) {
        if (patientId == null || patientId.isBlank() || patientId.length() > 120) return 0;
        var p = patients.find(ctx.tenantId(), patientId, false);
        if (p.isEmpty()) return 0;
        int n = wristbands.revokeActiveIssuedBefore(ctx.tenantId(), patientId, dischargedAt == null ? Instant.now(clock) : dischargedAt, DISCHARGE_ACTOR, Instant.now(clock).truncatedTo(ChronoUnit.MICROS));
        if (n > 0) {
            events.publish(ctx, p.get().facilityId(), patientId, "patient_access.wristband.revoked", "{\"patientId\":\"" + patientId + "\",\"reason\":\"discharge\"}");
            audit.record(ctx, p.get().facilityId(), "UPDATE_PATIENT", patientId, "Patient wristband revoked on discharge");
        }
        return n;
    }

    public PrecautionView startPrecaution(TenantContext ctx, String patientId, String type, String note, String idempotencyKey) {
        requireRole(ctx, PRECAUTION_WRITE_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        if (type == null || !PRECAUTION_TYPES.contains(type)) throw new Failure(Kind.INVALID, "type must be one of contact, droplet, airborne, protective");
        String n = note == null || note.isBlank() ? null : note;
        if (n != null && n.length() > 500) throw new Failure(Kind.INVALID, "note too long (max 500)");
        String hash = IdempotencyKeys.sha256("precaution|" + patientId + "|" + type + "|" + n);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                var x = precautionRepo().find(ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                if (!ctx.canAccessFacility(x.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                return view(x);
            }
            Patient p = load(ctx, patientId);
            if (precautionRepo().activeExists(ctx.tenantId(), p.id(), type)) throw new Failure(Kind.STATE_CONFLICT, "this precaution is already active for the patient");
            var x = new PrecautionRepository.Precaution(java.util.UUID.randomUUID().toString(), p.id(), p.facilityId(), type, n, Instant.now(clock).truncatedTo(ChronoUnit.MICROS),
                    ctx.actorId(), null, null, 1);
            precautionRepo().insert(ctx.tenantId(), x);
            events.publish(ctx, p.facilityId(), p.id(), "patient_access.precaution.started", "{\"patientId\":\"" + p.id() + "\",\"precautionId\":\"" + x.id() + "\",\"type\":\"" + type + "\"}");
            audit.record(ctx, p.facilityId(), "UPDATE_PATIENT", p.id(), "Patient precaution started (" + type + ")");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, x.id());
            return view(x);
        });
    }

    public PrecautionView endPrecaution(TenantContext ctx, String patientId, String precautionId, String ifMatch) {
        requireRole(ctx, PRECAUTION_WRITE_ROLES);
        if (ifMatch == null || ifMatch.isBlank()) throw new Failure(Kind.INVALID, "If-Match header (precaution version) is required");
        long v;
        try { v = Long.parseLong(ifMatch.replace("W/", "").replace("\"", "").trim()); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "invalid If-Match"); }
        return tx.execute(ctx, () -> {
            Patient p = load(ctx, patientId);
            var x = precautionRepo().find(ctx.tenantId(), precautionId == null ? "" : precautionId).filter(y -> y.patientId().equals(p.id()))
                    .orElseThrow(() -> new Failure(Kind.NOT_FOUND, "precaution not found"));
            if (!x.active()) throw new Failure(Kind.STATE_CONFLICT, "precaution already ended");
            if (x.version() != v) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + x.version());
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            if (!precautionRepo().end(ctx.tenantId(), x.id(), ctx.actorId(), now, v)) throw new Failure(Kind.VERSION_CONFLICT, "precaution changed concurrently");
            events.publish(ctx, p.facilityId(), p.id(), "patient_access.precaution.ended", "{\"patientId\":\"" + p.id() + "\",\"precautionId\":\"" + x.id() + "\",\"type\":\"" + x.type() + "\"}");
            audit.record(ctx, p.facilityId(), "UPDATE_PATIENT", p.id(), "Patient precaution ended (" + x.type() + ")");
            return view(new PrecautionRepository.Precaution(x.id(), x.patientId(), x.facilityId(), x.type(), x.note(), x.startedAt(), x.startedBy(), now, ctx.actorId(), v + 1));
        });
    }

    private PrecautionRepository precautionRepo() {
        if (precautions == null) throw new Failure(Kind.NOT_FOUND, "patient precautions are not configured");
        return precautions;
    }

    static PrecautionView view(PrecautionRepository.Precaution x) {
        return new PrecautionView(x.id(), x.patientId(), x.facilityId(), x.type(), x.note(), x.startedAt(), x.startedBy(), x.endedAt(), x.endedBy(), x.active(), x.version());
    }

    static WristbandView view(WristbandRepository.Wristband w) {
        return new WristbandView(w.code(), w.patientId(), w.facilityId(), w.issuedBy(), w.issuedAt(), w.active(), w.revokedAt());
    }

    static String newCode() {
        byte[] b = new byte[17];
        RANDOM.nextBytes(b);
        StringBuilder s = new StringBuilder("WB-");
        int buffer = 0, bits = 0;
        for (byte x : b) {
            buffer = (buffer << 8) | (x & 0xff); bits += 8;
            while (bits >= 5 && s.length() < 29) { s.append(B32[(buffer >> (bits - 5)) & 31]); bits -= 5; }
        }
        return s.toString();
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }
}
