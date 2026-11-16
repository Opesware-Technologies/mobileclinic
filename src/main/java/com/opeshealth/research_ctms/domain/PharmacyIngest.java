package com.opeshealth.research_ctms.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import tools.jackson.databind.JsonNode;

/**
 * HL7 FHIR R4 MedicationDispense bundle parsing and idempotent de-duplication. Parity with clinicalDeidentifier.parseFhirR4BundleToIngestions and offlineSqlEngine.ingestFhirR4Bundle (D1610).
 * Differences from the TypeScript (each a defect or an invented value there): unit cost is NEVER invented (the TypeScript hard-codes 250 XAF, D1613): it comes from a configured price, otherwise it stays null and so does the total;
 * the batch number is not fabricated from the clock; ids come from an injected supplier. Nothing here licenses, sells or pays out data (research_data stays locked off).
 */
public final class PharmacyIngest {
    private PharmacyIngest() {}

    public record Facility(String id, String name, String code, String region) {}

    public record Record(String facilityId, String facilityName, String facilityCode, String facilityRegion, String patientId, String patientName, String dateOfBirth, String gender, String phone, String nationalHealthId,
                         String clinicNumber, String village, String healthDistrict, String prescriberId, String prescriberName, String prescriberRole, String medicationName, String genericName, String atcCode, String drugCategory,
                         String formulation, String dosage, String frequency, int durationDays, double quantityDispensed, String unit, String expiryDate, String indicationIcd10, String indicationDescription,
                         BigDecimal unitCost, BigDecimal totalCost, String paymentMethod, String fhirExternalKey) {}

    public record Parsed(List<Record> records, List<String> errors) {}

    public record Result(int ingestedCount, int skippedDuplicatesCount, List<Record> accepted, List<String> errors, boolean deadLettered) {}

    public static final Facility DEFAULT_FACILITY = new Facility("th-hgy-001", "Hôpital Général de Yaoundé (FHIR Partner Gateway)", "MIN-FHIR-GW01", "Centre");

    static String drugCategory(String atc) { return FhirDispenseBundle.drugCategory(atc); }

    private static final FhirDispenseBundle.Dialect DIALECT = FhirDispenseBundle.Dialect.JSON_TEXT;

    private static String s(JsonNode n, String fallback) { return DIALECT.str(n, fallback); }

    private static String or(String v, String fallback) { return v == null ? fallback : v; }

    /**
     * Bundle reading is {@link FhirDispenseBundle#parse} (the one parser, shared with {@link FhirDispenseIngest}); this applies the module 81 policy for absent fields (the TypeScript defaults) and keeps the identified
     * demographics. unitPrice is a configured price (null = none configured, costs stay null).
     */
    public static Parsed parse(JsonNode payload, Facility defaultFacility, BigDecimal unitPrice, Supplier<String> fallbackPatientId) {
        var bundle = FhirDispenseBundle.parse(payload, DIALECT);
        if (!bundle.errors().isEmpty()) return new Parsed(List.of(), bundle.errors());
        Facility fac = defaultFacility == null ? DEFAULT_FACILITY : defaultFacility;
        List<Record> out = new ArrayList<>();
        for (FhirDispenseBundle.Row row : bundle.rows()) {
            int idx = row.index();
            JsonNode patient = row.patient(), addr = row.address();
            JsonNode nameObj = FhirDispenseBundle.first(FhirDispenseBundle.get(patient, "name"));
            String given = "";
            if (nameObj != null && nameObj.get("given") != null && nameObj.get("given").isArray()) { List<String> g = new ArrayList<>(); nameObj.get("given").forEach(x -> g.add(x.asString(""))); given = String.join(" ", g); }
            String family = s(FhirDispenseBundle.get(nameObj, "family"), "");
            String text = s(FhirDispenseBundle.get(nameObj, "text"), "");
            String pid = or(row.patientId(), "");
            String name = !text.isEmpty() ? text : (given + " " + family).trim();
            if (name.isEmpty()) name = "FHIR Patient " + (pid.isEmpty() ? String.valueOf(idx + 1) : pid);
            JsonNode telecom = FhirDispenseBundle.first(FhirDispenseBundle.get(patient, "telecom"));
            String atc = or(row.atcCode(), "N02BE01");
            String medName = row.medicationText() != null ? row.medicationText() : or(row.medicationDisplay(), "Essential Medicine");
            double q = row.quantity() == null ? 10 : row.quantity();
            String g = or(row.gender(), "other");
            String gender = g.equals("male") || g.equals("female") ? g : "other";
            String extId = row.externalId();
            BigDecimal total = unitPrice == null ? null : unitPrice.multiply(BigDecimal.valueOf(q));
            String patientId = pid.isEmpty() ? fallbackPatientId.get() : pid;
            out.add(new Record(fac.id(), fac.name(), fac.code(), or(row.addressState(), fac.region()), patientId, name, or(row.birthDate(), "1990-01-01"), gender, s(FhirDispenseBundle.get(telecom, "value"), "+237 670 00 00 00"),
                    "FHIR-" + (pid.isEmpty() ? "EXT-" + idx : pid), "FHIR-CLN-" + (pid.isEmpty() ? String.valueOf(idx + 1) : pid), s(FhirDispenseBundle.get(addr, "city"), "Partner Catchment"), s(FhirDispenseBundle.get(addr, "district"), fac.region()), "fhir-ext-doc",
                    "Partner Pharmacy FHIR Clinician", "pharmacist", medName, or(row.medicationDisplay(), medName), atc, drugCategory(atc), "tablet", or(row.dosageText(), "1 tab BID"), "BID",
                    (int) (row.daysSupply() == null ? 5 : row.daysSupply().doubleValue()), q, or(row.unit(), "tablets"), "2028-12-31", or(row.indicationCode(), "R69"), or(row.indicationDisplay(), "FHIR Imported Clinical Indication"), unitPrice, total, "momo",
                    extId.isEmpty() ? null : fac.id() + "::" + extId));
        }
        return new Parsed(out, List.of());
    }

    /** Idempotent ingest: a record whose fhirExternalKey is already known (stored or earlier in the same bundle) is skipped. A parse failure dead-letters the payload and ingests nothing. */
    public static Result ingest(Parsed parsed, Set<String> existingKeys) {
        if (!parsed.errors().isEmpty() || parsed.records().isEmpty()) return new Result(0, 0, List.of(), parsed.errors().isEmpty() ? List.of("Empty MedicationDispense payload.") : parsed.errors(), true);
        Set<String> seen = new HashSet<>(existingKeys);
        List<Record> accepted = new ArrayList<>();
        int skipped = 0;
        for (Record r : parsed.records()) {
            if (r.fhirExternalKey() != null && seen.contains(r.fhirExternalKey())) { skipped++; continue; }
            if (r.fhirExternalKey() != null) seen.add(r.fhirExternalKey());
            accepted.add(r);
        }
        return new Result(accepted.size(), skipped, accepted, List.of(), false);
    }
}
