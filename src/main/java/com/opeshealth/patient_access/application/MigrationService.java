package com.opeshealth.patient_access.application;

import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.patient_access.domain.InsurancePolicy;
import com.opeshealth.patient_access.domain.InsuranceVerification;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Imports a legacy browser/localStorage export (the TypeScript {@code DatabaseState}) into the typed patient_access tables.
 * Admin only. Idempotent (existing ids are skipped, never overwritten), validating (bad records are reported, never abort the run),
 * order-preserving for referential integrity (patients, then policies, then verification logs) and reconciled: per entity counts plus an
 * order-independent SHA-256 checksum over the source records and over the same records read back from the database.
 *
 * <p>Legacy clinic numbers and registration times are PRESERVED (they are printed on patient cards); the facility counter is raised past
 * the highest imported number so new registrations cannot collide. Imported historical verification logs keep their original verifier text.
 */
public class MigrationService {
    public static final int MAX_RECORDS = 10_000;
    private static final Pattern TRAILING = Pattern.compile("^(.*-)0?(\\d+)$");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,120}");

    // ---- legacy input (field names as in src/types/index.ts) --------------------------------------------------------
    public record LegacyPatient(String id, String clinicNumber, String nationalHealthId, String fullName, Integer age, String gender, String phone,
                                String village, String region, String healthDistrict, Coord coordinates, String emergencyContact,
                                List<String> knownAllergies, List<String> chronicConditions, String preferredLanguage, String registeredAt) {}
    public record Coord(double lat, double lng) {}
    public record LegacyPolicy(String id, String patientId, String provider, String policyNumber, String groupNumber, String expiryDate,
                               String coverageLevel, String status, String lastVerifiedAt) {}
    public record LegacyVerification(String id, String policyId, String timestamp, String status, String message, String verifiedBy, Boolean isOfflineOverride) {}
    public record LegacyExport(List<LegacyPatient> patients, List<LegacyPolicy> policies, List<LegacyVerification> verificationLogs) {}

    // ---- report -------------------------------------------------------------------------------------------------------
    public record Rejection(String id, String reason) {}
    public record EntityReport(String entity, int source, int imported, int skippedExisting, int rejected, List<Rejection> rejections,
                               String sourceChecksum, String targetChecksum, boolean checksumMatch) {}
    public record Report(String runId, boolean dryRun, String facilityId, List<EntityReport> entities, boolean reconciled) {}

    private final TenantScopedTransactions tx;
    private final PatientRepository patients;
    private final InsuranceRepository insurance;
    private final PatientService.Events events;
    private final Clock clock;

    public MigrationService(TenantScopedTransactions tx, PatientRepository patients, InsuranceRepository insurance, PatientService.Events events, Clock clock) {
        this.tx = tx; this.patients = patients; this.insurance = insurance; this.events = events; this.clock = clock;
    }

    public Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new PatientAccessException(Kind.FORBIDDEN, "role not permitted");
        if (!ctx.canAccessFacility(facilityId)) throw new PatientAccessException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        if (facilityId == null || facilityId.isBlank()) throw new PatientAccessException(Kind.INVALID, "facilityId is required");
        List<LegacyPatient> ps = nz(export == null ? null : export.patients());
        List<LegacyPolicy> pols = nz(export == null ? null : export.policies());
        List<LegacyVerification> vs = nz(export == null ? null : export.verificationLogs());
        if (ps.size() > MAX_RECORDS || pols.size() > MAX_RECORDS || vs.size() > MAX_RECORDS) {
            throw new PatientAccessException(Kind.INVALID, "at most " + MAX_RECORDS + " records per entity per run; split the export");
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Set<String> okPatients = new HashSet<>();
            Set<String> okPolicies = new HashSet<>();
            EntityReport pr = importPatients(ctx, facilityId, ps, dryRun, okPatients);
            EntityReport polr = importPolicies(ctx, facilityId, pols, dryRun, okPatients, okPolicies);
            EntityReport vr = importVerifications(ctx, facilityId, vs, dryRun, okPolicies);
            List<EntityReport> all = List.of(pr, polr, vr);
            Report report = new Report(runId, dryRun, facilityId, all, all.stream().allMatch(e -> e.checksumMatch() && e.source() == e.imported() + e.skippedExisting() + e.rejected()));
            patients.saveMigrationRun(ctx.tenantId(), runId, facilityId, ctx.actorId(), dryRun, toJson(report));
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "patient_access.migration.completed",
                        "{\"runId\":\"" + runId + "\",\"patients\":" + pr.imported() + ",\"policies\":" + polr.imported() + ",\"verifications\":" + vr.imported() + "}");
            }
            return report;
        });
    }

    // ---- patients -----------------------------------------------------------------------------------------------------
    private EntityReport importPatients(TenantContext ctx, String facility, List<LegacyPatient> src, boolean dryRun, Set<String> accepted) {
        List<Rejection> rej = new ArrayList<>();
        List<String> sourceLines = new ArrayList<>();
        List<String> targetLines = new ArrayList<>();
        Set<String> numbersInBatch = new HashSet<>();
        int imported = 0, skipped = 0;
        long maxSeq = -1;
        String prefixForMax = null;
        for (LegacyPatient lp : src) {
            String id = lp == null ? null : lp.id();
            try {
                Patient p = toPatient(lp, facility);
                if (accepted.contains(p.id())) {            // repeated inside this file: same outcome in a dry run and a real run
                    skipped++;
                    sourceLines.add(line(p));
                    targetLines.add(line(p));
                    continue;
                }
                Optional<Patient> existing = patients.find(ctx.tenantId(), p.id(), true);
                if (existing.isPresent()) {
                    if (!java.util.Objects.equals(existing.get().facilityId(), facility)) {
                        rej.add(new Rejection(id, "patient id already exists in another facility"));
                        continue;
                    }
                    skipped++;
                    accepted.add(p.id());
                    sourceLines.add(line(p));
                    targetLines.add(line(existing.get()));
                    continue;
                }
                if (!numbersInBatch.add(p.clinicNumber()) || patients.clinicNumberTaken(ctx.tenantId(), facility, p.clinicNumber())) {
                    rej.add(new Rejection(id, "clinic number already used: " + p.clinicNumber()));
                    continue;
                }
                sourceLines.add(line(p));
                accepted.add(p.id());
                if (!dryRun) {
                    patients.insert(ctx.tenantId(), p, ctx.actorId());
                    targetLines.add(line(patients.find(ctx.tenantId(), p.id(), true).orElseThrow()));
                    Matcher m = TRAILING.matcher(p.clinicNumber());
                    if (m.matches()) { maxSeq = Math.max(maxSeq, Long.parseLong(m.group(2))); }
                } else {
                    targetLines.add(line(p));   // a dry run reconciles the parsed records with themselves
                }
                imported++;
            } catch (RuntimeException e) {
                rej.add(new Rejection(id, e.getMessage() == null ? "invalid record" : e.getMessage()));
            }
        }
        if (!dryRun && maxSeq >= 0) patients.ensureCounterAtLeast(ctx.tenantId(), facility, PatientService.COUNTER, maxSeq + 1);
        return report("patients", src.size(), imported, skipped, rej, sourceLines, targetLines);
    }

    private Patient toPatient(LegacyPatient lp, String facility) {
        if (lp == null) throw new IllegalArgumentException("empty record");
        if (lp.id() == null || !ID.matcher(lp.id()).matches()) throw new IllegalArgumentException("invalid id");
        if (lp.clinicNumber() == null || lp.clinicNumber().isBlank() || lp.clinicNumber().length() > 40) throw new IllegalArgumentException("invalid clinic number");
        if (lp.age() == null) throw new IllegalArgumentException("age is required");
        if (lp.gender() == null) throw new IllegalArgumentException("gender is required");
        len(lp.fullName(), 200, "fullName"); len(lp.phone(), 40, "phone"); len(lp.village(), 120, "village"); len(lp.region(), 80, "region");
        len(lp.healthDistrict(), 120, "healthDistrict"); len(lp.emergencyContact(), 200, "emergencyContact"); len(lp.nationalHealthId(), 64, "nationalHealthId");
        if (lp.knownAllergies() != null) lp.knownAllergies().forEach(a -> len(a, 200, "allergy"));
        if (lp.chronicConditions() != null) lp.chronicConditions().forEach(a -> len(a, 200, "chronic condition"));
        Instant registered;
        try {
            registered = lp.registeredAt() == null ? Instant.now(clock) : Instant.parse(lp.registeredAt());
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid registeredAt");
        }
        return new Patient(lp.id(), facility, lp.clinicNumber().trim(), blank(lp.nationalHealthId()), lp.fullName(), lp.age(), Patient.Gender.fromDb(lp.gender()),
                lp.phone(), lp.village(), blank(lp.region()), blank(lp.healthDistrict()), lp.coordinates() == null ? null : new Patient.Coordinates(round6(lp.coordinates().lat()), round6(lp.coordinates().lng())),
                blank(lp.emergencyContact()), lp.knownAllergies(), lp.chronicConditions(), lp.preferredLanguage() == null ? null : Patient.Language.fromDb(lp.preferredLanguage()),
                registered, 1);
    }

    // ---- policies -----------------------------------------------------------------------------------------------------
    private EntityReport importPolicies(TenantContext ctx, String facility, List<LegacyPolicy> src, boolean dryRun, Set<String> migratedPatients, Set<String> accepted) {
        List<Rejection> rej = new ArrayList<>();
        List<String> sourceLines = new ArrayList<>();
        List<String> targetLines = new ArrayList<>();
        Set<String> policyKeys = new HashSet<>();
        int imported = 0, skipped = 0;
        for (LegacyPolicy lp : src) {
            String id = lp == null ? null : lp.id();
            try {
                InsurancePolicy p = toPolicy(lp, facility);
                if (accepted.contains(p.id())) {
                    skipped++;
                    sourceLines.add(line(p));
                    targetLines.add(line(p));
                    continue;
                }
                String key = p.patientId() + "|" + p.provider().label() + "|" + p.policyNumber();
                Optional<InsurancePolicy> existing = insurance.findPolicy(ctx.tenantId(), p.id());
                if (existing.isPresent()) {
                    skipped++;
                    accepted.add(p.id());
                    sourceLines.add(line(p));
                    targetLines.add(line(existing.get()));
                    continue;
                }
                boolean patientKnown = migratedPatients.contains(p.patientId()) || patients.find(ctx.tenantId(), p.patientId(), true).isPresent();
                if (!patientKnown) { rej.add(new Rejection(id, "unknown patient " + p.patientId())); continue; }
                if (!policyKeys.add(key) || insurance.policyExists(ctx.tenantId(), p.patientId(), p.provider().label(), p.policyNumber())) {
                    rej.add(new Rejection(id, "patient already has that policy")); continue;
                }
                sourceLines.add(line(p));
                accepted.add(p.id());
                if (!dryRun) {
                    insurance.insertPolicy(ctx.tenantId(), p);
                    targetLines.add(line(insurance.findPolicy(ctx.tenantId(), p.id()).orElseThrow()));
                } else {
                    targetLines.add(line(p));
                }
                imported++;
            } catch (RuntimeException e) {
                rej.add(new Rejection(id, e.getMessage() == null ? "invalid record" : e.getMessage()));
            }
        }
        return report("policies", src.size(), imported, skipped, rej, sourceLines, targetLines);
    }

    private InsurancePolicy toPolicy(LegacyPolicy lp, String facility) {
        if (lp == null) throw new IllegalArgumentException("empty record");
        if (lp.id() == null || !ID.matcher(lp.id()).matches()) throw new IllegalArgumentException("invalid id");
        len(lp.policyNumber(), 80, "policyNumber"); len(lp.groupNumber(), 80, "groupNumber");
        if (lp.expiryDate() == null) throw new IllegalArgumentException("expiryDate is required");
        if (lp.provider() == null || lp.coverageLevel() == null || lp.status() == null) throw new IllegalArgumentException("provider, coverageLevel and status are required");
        return new InsurancePolicy(lp.id(), facility, lp.patientId(), InsurancePolicy.Provider.fromLabel(lp.provider()), lp.policyNumber(), blank(lp.groupNumber()),
                LocalDate.parse(lp.expiryDate()), InsurancePolicy.CoverageLevel.fromLabel(lp.coverageLevel()), InsurancePolicy.Status.fromDb(lp.status()),
                lp.lastVerifiedAt() == null ? null : Instant.parse(lp.lastVerifiedAt()), 1);
    }

    // ---- verification logs ----------------------------------------------------------------------------------------------
    private EntityReport importVerifications(TenantContext ctx, String facility, List<LegacyVerification> src, boolean dryRun, Set<String> migratedPolicies) {
        List<Rejection> rej = new ArrayList<>();
        List<String> sourceLines = new ArrayList<>();
        List<String> targetLines = new ArrayList<>();
        Set<String> seenVerifications = new HashSet<>();
        int imported = 0, skipped = 0;
        for (LegacyVerification lv : src) {
            String id = lv == null ? null : lv.id();
            try {
                InsuranceVerification v = toVerification(lv);
                if (!seenVerifications.add(v.id())) {
                    skipped++;
                    sourceLines.add(line(v));
                    targetLines.add(line(v));
                    continue;
                }
                if (insurance.verificationExists(ctx.tenantId(), v.id())) {
                    skipped++;
                    sourceLines.add(line(v));
                    targetLines.add(line(insurance.verificationsOfPolicy(ctx.tenantId(), v.policyId()).stream().filter(x -> x.id().equals(v.id())).findFirst().orElseThrow()));
                    continue;
                }
                boolean policyKnown = migratedPolicies.contains(v.policyId()) || insurance.findPolicy(ctx.tenantId(), v.policyId()).isPresent();
                if (!policyKnown) { rej.add(new Rejection(id, "unknown policy " + v.policyId())); continue; }
                sourceLines.add(line(v));
                if (!dryRun) {
                    insurance.insertVerification(ctx.tenantId(), facility, v);
                    targetLines.add(line(insurance.verificationsOfPolicy(ctx.tenantId(), v.policyId()).stream().filter(x -> x.id().equals(v.id())).findFirst().orElseThrow()));
                } else {
                    targetLines.add(line(v));
                }
                imported++;
            } catch (RuntimeException e) {
                rej.add(new Rejection(id, e.getMessage() == null ? "invalid record" : e.getMessage()));
            }
        }
        return report("verificationLogs", src.size(), imported, skipped, rej, sourceLines, targetLines);
    }

    private InsuranceVerification toVerification(LegacyVerification lv) {
        if (lv == null) throw new IllegalArgumentException("empty record");
        if (lv.id() == null || !ID.matcher(lv.id()).matches()) throw new IllegalArgumentException("invalid id");
        len(lv.message(), 500, "message"); len(lv.verifiedBy(), 120, "verifiedBy");
        if (lv.policyId() == null || lv.timestamp() == null || lv.status() == null || lv.message() == null || lv.verifiedBy() == null) throw new IllegalArgumentException("missing required field");
        return new InsuranceVerification(lv.id(), lv.policyId(), Instant.parse(lv.timestamp()), InsuranceVerification.Result.fromDb(lv.status()), lv.message(), lv.verifiedBy(),
                Boolean.TRUE.equals(lv.isOfflineOverride()));
    }

    // ---- reconciliation helpers --------------------------------------------------------------------------------------------
    /** Canonical text of a patient; identical on the source side and when read back from the database. */
    static String line(Patient p) {
        return String.join("|", "P", p.id(), p.clinicNumber(), n(p.nationalHealthId()), p.fullName(), String.valueOf(p.ageYears()), p.gender().db(), p.phone(), p.village(),
                n(p.region()), n(p.healthDistrict()), p.coordinates() == null ? "" : p.coordinates().lat() + "," + p.coordinates().lng(), n(p.emergencyContact()),
                String.join(";", p.knownAllergies()), String.join(";", p.chronicConditions()), p.preferredLanguage() == null ? "" : p.preferredLanguage().db(), String.valueOf(p.registeredAt().toEpochMilli()));
    }

    static String line(InsurancePolicy p) {
        return String.join("|", "I", p.id(), p.patientId(), p.provider().label(), p.policyNumber(), n(p.groupNumber()), p.expiryDate().toString(), p.coverageLevel().label(),
                p.status().db(), p.lastVerifiedAt() == null ? "" : String.valueOf(p.lastVerifiedAt().toEpochMilli()));
    }

    static String line(InsuranceVerification v) {
        return String.join("|", "V", v.id(), v.policyId(), String.valueOf(v.verifiedAt().toEpochMilli()), v.status().db(), v.message(), v.verifiedBy(), String.valueOf(v.offlineOverride()));
    }

    private static EntityReport report(String entity, int source, int imported, int skipped, List<Rejection> rej, List<String> srcLines, List<String> tgtLines) {
        String s = checksum(srcLines), t = checksum(tgtLines);
        return new EntityReport(entity, source, imported, skipped, rej.size(), List.copyOf(rej.subList(0, Math.min(rej.size(), 200))), s, t, s.equals(t));
    }

    /** Order-independent: SHA-256 over the sorted per-record SHA-256 hashes. */
    static String checksum(List<String> lines) {
        List<String> hashes = new ArrayList<>();
        for (String l : lines) hashes.add(IdempotencyStore.sha256(l));
        java.util.Collections.sort(hashes);
        return IdempotencyStore.sha256(String.join("\n", hashes));
    }

    /** Columns hold numeric(9,6); coordinates are normalised to 6 decimals (~0.1 m) so reconciliation compares like with like. */
    private static double round6(double v) { return Math.round(v * 1_000_000d) / 1_000_000d; }

    private static void len(String s, int max, String field) {
        if (s != null && s.length() > max) throw new IllegalArgumentException(field + " is longer than " + max + " characters");
    }

    private static <T> List<T> nz(List<T> l) { return l == null ? List.of() : l; }
    private static String n(String s) { return s == null ? "" : s; }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s; }

    private static String toJson(Report r) {
        try {
            return tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(r);
        } catch (RuntimeException e) {
            throw new IllegalStateException(e);
        }
    }
}
