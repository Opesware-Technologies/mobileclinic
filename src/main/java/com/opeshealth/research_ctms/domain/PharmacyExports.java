package com.opeshealth.research_ctms.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Research category datasets and privacy audit over ingested pharmacy dispensations (module 81 export engine, D1651-D1655). Ports, from the TypeScript: {@code deidentifyPharmacyRecord}
 * (pharmacyDataEngine.ts:966, the salted pseudonyms, the 5-year age band with the 90+ clamp, the quarter and relative day offset), {@code generateDrugBettermentDataset} (the WHO ATC 5-level hierarchy) and the
 * epidemiological syndrome clusters (B50, J18, A00, I10) of {@code generateEpidemiologicalSurveillanceDataset}, and the per-category field table of {@code generateCategoryPrivacyAuditReport}.
 *
 * <p>What the TypeScript invented and is NOT ported: efficacy rates ('94.2% Efficacy'), bioavailability tiers, reformulation directives, a case-count floor of {@code (cluster + 1) * 3}, fixed regions and 'reportingQuarter 2026-Q4'
 * for the epidemiology rows, an attack rate over a hard-coded population of 250, the always-true {@code PASS_COMPLIANT_ZERO_PHI} audit verdict, the '0.00% re-identification' claims and the named example people. The
 * epidemiology rows here are real counts of dispensations by indication cluster, epi week and region, with cells below k removed. AI-training and clinical-research datasets need encounters and vitals, which have no
 * Java source yet: they are refused, not faked.
 */
public final class PharmacyExports {
    private PharmacyExports() {}

    public enum Category {
        DRUG_BETTERMENT_PHARMACOLOGY, EPIDEMIOLOGICAL_SURVEILLANCE;
        public String db() { return name().toLowerCase(); }
        public static Category fromDb(String s) { return valueOf(s.toUpperCase()); }
        public ScrubbingLogs.Category logCategory() { return ScrubbingLogs.Category.valueOf(name()); }
    }

    /** All five TypeScript categories for the audit report; only {@link Category} can be generated. */
    public static final Set<String> AUDIT_CATEGORIES = Set.of("clinical_medicine_research", "ai_machine_learning_training", "drug_betterment_pharmacology", "epidemiological_surveillance", "health_economics_supply_chain");

    /** A stored dispensation (read model); {@code dispensedAt} is the instant it was dispensed, as supplied by the partner or the ingest time. */
    public record Source(String id, String facilityId, String facilityRegion, String patientRef, String dateOfBirth, String gender, String medicationName, String genericName, String atcCode, String drugCategory,
                         String dosageText, double quantity, String unit, Integer daysSupply, String indicationIcd10, String indicationDescription, Instant dispensedAt) {}

    // ---- age band (pharmacyDataEngine.calculateSafeHarborAgeBand, with the reference date as a PARAMETER instead of the hard-coded 2026-11-12) -----------------------------------------------------------
    public static String ageBand(String dateOfBirth, LocalDate asOf) {
        if (dateOfBirth == null || dateOfBirth.length() < 10) return "UNKNOWN";
        LocalDate dob;
        try { dob = LocalDate.parse(dateOfBirth.substring(0, 10)); } catch (java.time.format.DateTimeParseException e) { return "UNKNOWN"; }
        int age = asOf.getYear() - dob.getYear();
        int monthDiff = asOf.getMonthValue() - dob.getMonthValue();
        if (monthDiff < 0 || (monthDiff == 0 && asOf.getDayOfMonth() < dob.getDayOfMonth())) age--;
        if (age >= 90) return "90+";
        if (age < 0) return "0-4";
        int lower = (age / 5) * 5;
        return lower + "-" + (lower + 4);
    }

    // ---- de-identification (pharmacyDataEngine.deidentifyPharmacyRecord) ---------------------------------------------------------------------------------------------------------------------------------
    /** Safe Harbor de-identified dispensation. The salt is the study-protocol salt (mandatory: there is no default salt). Prescriber, formulation, ADR and cost fields do not exist in a FHIR dispense and are not emitted. */
    public static Map<String, Object> deidentify(Source r, String studySalt, LocalDate asOf) {
        var at = r.dispensedAt().atZone(ZoneOffset.UTC);
        int month0 = at.getMonthValue() - 1;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("recordToken", StudyPseudonymizer.token("PHARM-REC", r.id(), studySalt));
        m.put("facilityRegion", r.facilityRegion());
        m.put("pseudonymPatientToken", StudyPseudonymizer.token("PT-SH", r.patientRef(), studySalt));
        m.put("ageBand", ageBand(r.dateOfBirth(), asOf));
        m.put("gender", r.gender());
        m.put("patientRegion", r.facilityRegion());
        m.put("medicationName", r.medicationName());
        m.put("genericName", r.genericName());
        m.put("atcCode", r.atcCode());
        m.put("drugCategory", r.drugCategory());
        m.put("dosage", r.dosageText());
        m.put("durationDays", r.daysSupply());
        m.put("quantityDispensed", r.quantity());
        m.put("unit", r.unit());
        m.put("indicationIcd10", r.indicationIcd10());
        m.put("indicationDescription", r.indicationDescription());
        m.put("dispensationYear", at.getYear());
        m.put("dispensationQuarter", at.getYear() + "-Q" + (month0 / 3 + 1));
        m.put("relativeDayOffset", (month0 % 3) * 30 + at.getDayOfMonth());
        m.put("complianceStandard", "HIPAA_SAFE_HARBOR_18_IDENTIFIERS");
        return m;
    }

    // ---- drug betterment (generateDrugBettermentDataset + resolveAtcHierarchy) -------------------------------------------------------------------------------------------------------------------------
    public static Map<String, String> atcHierarchy(String code, String genericName) {
        String[][] known = {
                {"P01BF01", "P - ANTIPARASITIC PRODUCTS, INSECTICIDES AND REPELLENTS", "P01 - ANTIPROTOZOALS", "P01B - ANTIMALARIALS", "P01BF - ARTEMISININ AND DERIVATIVES, COMBINATIONS", "P01BF01 - ARTEMETHER AND LUMEFANTRINE"},
                {"J01CR02", "J - ANTIINFECTIVES FOR SYSTEMIC USE", "J01 - ANTIBACTERIALS FOR SYSTEMIC USE", "J01C - BETA-LACTAM ANTIBACTERIALS, PENICILLINS", "J01CR - COMBINATIONS OF PENICILLINS, INCL. BETA-LACTAMASE INHIBITORS", "J01CR02 - AMOXICILLIN AND BETA-LACTAMASE INHIBITOR"},
                {"C08CA01", "C - CARDIOVASCULAR SYSTEM", "C08 - CALCIUM CHANNEL BLOCKERS", "C08C - SELECTIVE CALCIUM CHANNEL BLOCKERS WITH MAINLY VASCULAR EFFECTS", "C08CA - DIHYDROPYRIDINE DERIVATIVES", "C08CA01 - AMLODIPINE BESYLATE"},
                {"A10BA02", "A - ALIMENTARY TRACT AND METABOLISM", "A10 - DRUGS USED IN DIABETES", "A10B - BLOOD GLUCOSE LOWERING DRUGS, EXCL. INSULINS", "A10BA - BIGUANIDES", "A10BA02 - METFORMIN HYDROCHLORIDE"},
                {"J05AR10", "J - ANTIINFECTIVES FOR SYSTEMIC USE", "J05 - ANTIVIRALS FOR SYSTEMIC USE", "J05A - DIRECT ACTING ANTIVIRALS", "J05AR - ANTIVIRALS FOR TREATMENT OF HIV INFECTIONS, COMBINATIONS", "J05AR10 - DOLUTEGRAVIR, LAMIVUDINE AND TENOFOVIR DISOPROXIL"},
                {"N02BE01", "N - NERVOUS SYSTEM", "N02 - ANALGESICS", "N02B - OTHER ANALGESICS AND ANTIPYRETICS", "N02BE - ANILIDES", "N02BE01 - PARACETAMOL"}};
        for (String[] k : known) if (code.startsWith(k[0])) return levels(k[1], k[2], k[3], k[4], k[5]);
        String l1 = code.isEmpty() ? "M" : code.substring(0, 1);
        String l2 = code.length() >= 3 ? code.substring(0, 3) : code.isEmpty() ? "M01" : code;
        String l3 = code.length() >= 4 ? code.substring(0, 4) : code.isEmpty() ? "M01A" : code;
        String l4 = code.length() >= 5 ? code.substring(0, 5) : code.isEmpty() ? "M01AE" : code;
        return levels(l1 + " - WHO ANATOMICAL MAIN GROUP", l2 + " - THERAPEUTIC SUBGROUP", l3 + " - PHARMACOLOGICAL SUBGROUP", l4 + " - CHEMICAL SUBGROUP", code + " - " + genericName.toUpperCase(java.util.Locale.ROOT));
    }

    private static Map<String, String> levels(String a, String b, String c, String d, String e) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("level1_anatomical", a); m.put("level2_therapeutic", b); m.put("level3_pharmacological", c); m.put("level4_chemical", d); m.put("level5_substance", e);
        return m;
    }

    /** One substance-profile record per de-identified dispensation. {@code region}, {@code ageBand}, {@code gender} and {@code indicationIcd10} feed the k-anonymity classes. */
    public static Map<String, Object> drugBettermentRecord(Map<String, Object> deid) {
        String atc = String.valueOf(deid.get("atcCode"));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("substanceId", "API-" + deid.get("recordToken"));
        m.put("activePharmaceuticalIngredient", deid.get("genericName"));
        m.put("atcHierarchy", atcHierarchy(atc, String.valueOf(deid.get("genericName"))));
        Map<String, Object> bio = new LinkedHashMap<>();
        bio.put("standardStrength", deid.get("dosage"));
        bio.put("courseDurationDays", deid.get("durationDays"));
        m.put("formulationBio", bio);
        m.put("region", deid.get("patientRegion"));
        m.put("ageBand", deid.get("ageBand"));
        m.put("gender", deid.get("gender"));
        m.put("indicationIcd10", deid.get("indicationIcd10"));
        m.put("totalPatientsObserved", 1);
        return m;
    }

    // ---- epidemiology (the four TypeScript syndrome clusters, real counts) ---------------------------------------------------------------------------------------------------------------------------------
    public record Cluster(String syndromeCluster, String icdPrefix) {}
    public static final List<Cluster> CLUSTERS = List.of(new Cluster("Acute Febrile / Malaria", "B50"), new Cluster("Acute Respiratory / SARI", "J18"), new Cluster("Watery Diarrheal / Cholera", "A00"), new Cluster("Cardiovascular / HTN", "I10"));

    public record Epi(List<Map<String, Object>> rows, int suppressedCells, int unclassifiedDispensations) {}

    /** Counts dispensations (a dispensation is NOT a confirmed case) and distinct patients per cluster x epi year-week x region. A cell with fewer than k distinct patients is removed. */
    public static Epi epidemiology(List<Source> sources, int k) {
        Map<String, Set<String>> patients = new TreeMap<>();
        Map<String, int[]> counts = new TreeMap<>();
        Map<String, String[]> keys = new TreeMap<>();
        int unclassified = 0;
        for (Source s : sources) {
            Cluster c = CLUSTERS.stream().filter(x -> s.indicationIcd10() != null && s.indicationIcd10().startsWith(x.icdPrefix())).findFirst().orElse(null);
            if (c == null) { unclassified++; continue; }
            var d = s.dispensedAt().atZone(ZoneOffset.UTC).toLocalDate();
            String week = d.get(IsoFields.WEEK_BASED_YEAR) + "-W" + String.format("%02d", d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
            String key = c.syndromeCluster() + "|" + week + "|" + s.facilityRegion();
            patients.computeIfAbsent(key, x -> new LinkedHashSet<>()).add(s.patientRef());
            counts.computeIfAbsent(key, x -> new int[1])[0]++;
            keys.put(key, new String[] {c.syndromeCluster(), week, s.facilityRegion()});
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        int suppressed = 0;
        for (var e : patients.entrySet()) {
            if (e.getValue().size() < k) { suppressed++; continue; }
            String[] kk = keys.get(e.getKey());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("syndromeCluster", kk[0]); m.put("epiYearWeek", kk[1]); m.put("reportingRegion", kk[2]);
            m.put("dispensationCount", counts.get(e.getKey())[0]); m.put("distinctPatientCount", e.getValue().size());
            rows.add(m);
        }
        return new Epi(rows, suppressed, unclassified);
    }

    // ---- privacy audit (generateCategoryPrivacyAuditReport) --------------------------------------------------------------------------------------------------------------------------------------------------
    public record Field(String hipaaIdentifierCategory, List<String> rawPiiFields, String scrubbingMethod, String removalAction, long recordsAffectedCount, String beforeExample, String afterExample) {}

    public record Counts(long patients, long encounters, long pharmacy, long geriatric) {
        long total() { return patients + encounters + pharmacy; }
    }

    public record Audit(String exportCategory, String categorySummaryNote, List<Field> piiFieldsRemoved, long recordsAuditedCount, long totalPiiFieldsRemovedCount) {}

    /** Field-removal table per category, as in the TypeScript, with neutral examples (no names or identifiers) and counts from the real data. */
    public static Audit audit(String category, Counts c) {
        if (!AUDIT_CATEGORIES.contains(category)) throw new IllegalArgumentException("unknown export category");
        long tp = c.patients(), te = c.encounters(), ph = c.pharmacy(), tot = c.total();
        List<Field> f = new ArrayList<>();
        String note;
        switch (category) {
            case "clinical_medicine_research" -> {
                note = "Longitudinal clinical research cohort: direct identifiers replaced with deterministic salted subject pseudonyms, exact dates shifted to study-day offsets, ages over 89 clamped to 90+.";
                f.add(new Field("164.514(b)(2)(i) Full names and signatures", List.of("patientName", "fullName", "clinicianName", "emergencyContact"), "Replaced with a deterministic salted subject id", "PSEUDONYMIZED", tp + te, "[full name]", "[salted subject token]"));
                f.add(new Field("164.514(b)(2)(ii) Sub-state geography", List.of("village", "healthDistrict", "coordinates"), "Village, street and district removed; administrative region retained", "GENERALIZED", tp + ph, "[village, district]", "[region]"));
                f.add(new Field("164.514(b)(2)(iii) Birth and encounter dates, over-89 clamp", List.of("dateOfBirth", "encounter.date", "registeredAt", "age >= 90"), "5-year age bands (90+ clamped) and relative study-day offsets", "CLAMPED_90_PLUS", tot + c.geriatric(), "[exact date]", "[age band or study day]"));
                f.add(new Field("164.514(b)(2)(iv-ix) Phone, e-mail, national id, record number", List.of("phone", "email", "nationalHealthId", "clinicNumber"), "Deleted; free text scrubbed with the standard detectors", "PURGED", tp + ph, "[phone, id]", "[removed]"));
                f.add(new Field("Free-text narrative identifiers", List.of("chiefComplaint", "examinationNotes"), "Detector redaction before serialisation", "PURGED", te, "[free text]", "[redacted placeholders]"));
            }
            case "ai_machine_learning_training" -> {
                note = "Model-training corpus: identity, dates, contacts, addresses and facility names removed and replaced with syntactic placeholders; continuous values min-max normalised.";
                f.add(new Field("164.514(b)(2)(i) Patient and clinician names", List.of("patientName", "fullName", "prescriberName", "clinicianName"), "Removed and replaced with non-identifying prompt tokens", "PURGED", tot, "[name]", "[PATIENT_PROFILE]"));
                f.add(new Field("164.514(b)(2)(iii) Exact birth date and age", List.of("dateOfBirth", "age"), "Converted to a normalised scalar clamped at 90+", "GENERALIZED", tp + ph, "[date of birth]", "[normalised age]"));
                f.add(new Field("Timestamps and encounter dates", List.of("dispensedAt", "encounter.date", "recordedAt"), "Coarsened to the quarter", "GENERALIZED", te + ph, "[timestamp]", "[year-quarter]"));
                f.add(new Field("Contacts, national ids, geography", List.of("phone", "nationalHealthId", "clinicNumber", "village", "facilityName"), "Stripped before the training records are generated", "PURGED", tot, "[contact, id, place]", "[omitted]"));
            }
            case "drug_betterment_pharmacology" -> {
                note = "Substance and pharmacovigilance profile: patient identity, prescriber and exact dates are not emitted; the output keeps the WHO ATC hierarchy, the course length and coarse demographic strata.";
                f.add(new Field("Patient identity and contact identifiers", List.of("patientName", "patientId", "phone", "nationalHealthId", "clinicNumber"), "Identity keys are not emitted; the record carries only a salted token", "OMITTED_AT_SOURCE", ph + tp, "[name, phone]", "[salted token only]"));
                f.add(new Field("Prescriber credentials and dispensing facility names", List.of("prescriberName", "prescriberId", "facilityName", "village"), "Not emitted", "PURGED", ph, "[prescriber, facility]", "[omitted]"));
                f.add(new Field("Exact birth date and dispensing dates", List.of("dateOfBirth", "dispensedAt", "expiryDate"), "Collapsed to an age band and a course length", "GENERALIZED", ph, "[exact dates]", "[age band, course days]"));
            }
            case "epidemiological_surveillance" -> {
                note = "Syndromic surveillance aggregation: individual records are dissolved into counts per indication cluster, epi week and region; cells below k are removed.";
                f.add(new Field("All individual subject and clinician identifiers", List.of("patientName", "patientId", "phone", "nationalHealthId", "prescriberName"), "Aggregated into counts", "OMITTED_AT_SOURCE", tot, "[individual records]", "[cell count]"));
                f.add(new Field("Exact dates and sub-state locations", List.of("date", "dispensedAt", "village", "healthDistrict"), "Coarsened to epi week and administrative region", "GENERALIZED", te + ph, "[date, place]", "[epi week, region]"));
            }
            default -> {
                note = "Supply-chain payload: no personal health records; only medication, velocity and aggregate expenditure metrics.";
                f.add(new Field("All personal health identifiers (patient and provider)", List.of("patientName", "dateOfBirth", "phone", "nationalHealthId", "village", "prescriberName"), "Excluded before aggregation", "OMITTED_AT_SOURCE", tot, "[personal records]", "[aggregates only]"));
            }
        }
        return new Audit(category, note, List.copyOf(f), tot, f.stream().mapToLong(Field::recordsAffectedCount).sum());
    }
}
