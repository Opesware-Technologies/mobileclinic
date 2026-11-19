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
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "triage_nurse", "pharmacist", "lab_technician");
    public static final Set<String> ISSUE_ROLES = Set.of("admin", "clinician", "triage_nurse");
    /** Minimum-necessary patient lookup for the floor and desk roles that do not hold the full patient read (D760 desk roles included). */
    public static final Set<String> LOOKUP_ROLES = Set.of("admin", "clinician", "triage_nurse", "pharmacist", "lab_technician", "radiographer");
    public static final String ISOLATION_NOT_RECORDED = "not_recorded";

    public record Banner(String patientId, String facilityId, String fullName, int ageYears, String sex, String mrn, String nationalHealthId, List<String> allergies,
                         boolean allergiesRecorded, String isolation, long version) {}
    public record WristbandView(String code, String patientId, String facilityId, String issuedBy, Instant issuedAt, boolean active, Instant revokedAt) {}
    public record LookupRow(String patientId, String facilityId, String fullName, int ageYears, String sex, String mrn) {}
    public record LookupPage(List<LookupRow> items, String nextCursor) {}
    public record Lookup(WristbandView wristband, Banner banner) {}

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray();

    private final TenantScopedTransactions tx;
    private final PatientRepository patients;
    private final WristbandRepository wristbands;
    private final PatientService.Events events;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;
    private final Clock clock;

    public PatientBannerService(TenantScopedTransactions tx, PatientRepository patients, WristbandRepository wristbands, PatientService.Events events, IdempotencyKeys idempotency,
                                AuditRecorder audit, Clock clock) {
        this.tx = tx; this.patients = patients; this.wristbands = wristbands; this.events = events; this.idempotency = idempotency;
        this.audit = audit == null ? AuditRecorder.NONE : audit; this.clock = clock;
    }

    public void authorizeRead(TenantContext ctx) { requireRole(ctx, READ_ROLES); }
    public void authorizeLookup(TenantContext ctx) { requireRole(ctx, LOOKUP_ROLES); }
    public void authorizeIssue(TenantContext ctx) { requireRole(ctx, ISSUE_ROLES); }

    public Banner banner(TenantContext ctx, String patientId) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> banner(load(ctx, patientId)));
    }

    /** Search by name / clinic number / phone text (the patient list's own matching), at least 2 characters; identity fields only, facility-scoped, unarchived. */
    public LookupPage search(TenantContext ctx, String q, String cursor, int limit) {
        requireRole(ctx, LOOKUP_ROLES);
        String text = q == null ? "" : q.trim();
        if (text.length() < 2 || text.length() > 100) throw new Failure(Kind.INVALID, "q must be 2-100 characters");
        int l = Math.max(1, Math.min(limit, 50));
        if (cursor != null && !cursor.isBlank()) {
            try {
                String[] c = new String(java.util.Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
                Instant.parse(c[0]);
                if (c.length != 2) throw new IllegalArgumentException();
            } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "invalid cursor"); }
        }
        return tx.execute(ctx, () -> {
            var page = patients.list(ctx.tenantId(), new PatientRepository.Query(text, PatientRepository.AgeBracket.ALL, false, ctx.allowedFacilityIds()), cursor, l);
            return new LookupPage(page.items().stream().map(p -> new LookupRow(p.id(), p.facilityId(), p.fullName(), p.ageYears(), p.gender().db(), p.clinicNumber())).toList(), page.nextCursor());
        });
    }

    public Lookup lookup(TenantContext ctx, String code) {
        requireRole(ctx, READ_ROLES);
        if (code == null || !code.matches("^WB-[A-Z2-7]{26}$")) throw new Failure(Kind.NOT_FOUND, "wristband not found");
        return tx.execute(ctx, () -> {
            var w = wristbands.find(ctx.tenantId(), code).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "wristband not found"));
            if (!ctx.canAccessFacility(w.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (!w.active()) throw new Failure(Kind.STATE_CONFLICT, "wristband revoked: a newer wristband was issued for this patient");
            return new Lookup(view(w), banner(load(ctx, w.patientId())));
        });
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
            var w = new WristbandRepository.Wristband(newCode(), p.id(), p.facilityId(), ctx.actorId(), now, null, null);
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

    static Banner banner(Patient p) {
        List<String> allergies = p.knownAllergies() == null ? List.of() : List.copyOf(p.knownAllergies());
        return new Banner(p.id(), p.facilityId(), p.fullName(), p.ageYears(), p.gender().db(), p.clinicNumber(), p.nationalHealthId(), allergies, !allergies.isEmpty(),
                ISOLATION_NOT_RECORDED, p.version());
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
