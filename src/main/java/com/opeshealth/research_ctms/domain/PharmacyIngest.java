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

    static String drugCategory(String atc) {
        if (atc.startsWith("P01")) return "antimalarial";
        if (atc.startsWith("J01")) return "antibiotic";
        if (atc.startsWith("J05")) return "antiretroviral";
        if (atc.startsWith("C")) return "antihypertensive";
        if (atc.startsWith("A10")) return "antidiabetic";
        return "analgesic";
    }

    /** JavaScript String(x) || fallback for a node that may be absent, null or non-textual. */
    private static String s(JsonNode n, String fallback) {
        if (n == null || n.isMissingNode() || n.isNull()) return fallback;
        String v = n.isString() ? n.asString() : n.toString();
        return v.isEmpty() ? fallback : v;
    }

    private static JsonNode first(JsonNode arr) { return arr != null && arr.isArray() && arr.size() > 0 ? arr.get(0) : null; }

    private static JsonNode get(JsonNode n, String f) { return n == null ? null : n.get(f); }

    private static double num(JsonNode n, double fallback) {
        if (n == null || n.isNull()) return fallback;
        double v = n.isNumber() ? n.asDouble() : n.isString() ? parse(n.asString()) : 0;
        return v == 0 || Double.isNaN(v) ? fallback : v; // JS: Number(x || fallback)
    }

    private static double parse(String x) { try { return Double.parseDouble(x.trim()); } catch (NumberFormatException e) { return 0; } }

    /** unitPrice is a configured price (null = none configured, costs stay null). */
    public static Parsed parse(JsonNode payload, Facility defaultFacility, BigDecimal unitPrice, Supplier<String> fallbackPatientId) {
        if (payload == null || !payload.isObject()) return new Parsed(List.of(), List.of("Payload must be a valid JSON FHIR R4 Bundle object."));
        List<String> errors = new ArrayList<>();
        String rt = s(payload.get("resourceType"), "undefined");
        if (!"Bundle".equals(payload.path("resourceType").asString(""))) errors.add("Expected resourceType 'Bundle', got '" + rt + "'.");
        JsonNode entries = payload.get("entry");
        if (entries == null || !entries.isArray() || entries.size() == 0) errors.add("FHIR R4 Bundle must contain a non-empty entry array.");
        if (!errors.isEmpty()) return new Parsed(List.of(), errors);

        java.util.Map<String, JsonNode> patientByRef = new java.util.HashMap<>(), conditionBySubject = new java.util.HashMap<>();
        JsonNode fallbackPatient = null, fallbackCondition = null;
        List<JsonNode> dispenses = new ArrayList<>();
        for (JsonNode e : entries) {
            JsonNode res = e.get("resource");
            if (res == null || !res.isObject()) continue;
            String type = res.path("resourceType").asString("");
            if (type.equals("Patient")) {
                if (fallbackPatient == null) fallbackPatient = res;
                String id = s(res.get("id"), "");
                if (!id.isEmpty()) { patientByRef.put("Patient/" + id, res); patientByRef.put(id, res); }
            } else if (type.equals("Condition")) {
                if (fallbackCondition == null) fallbackCondition = res;
                String ref = s(get(res.get("subject"), "reference"), "");
                if (!ref.isEmpty()) conditionBySubject.put(ref, res);
            } else if (type.equals("MedicationDispense")) dispenses.add(res);
        }
        if (dispenses.isEmpty()) return new Parsed(List.of(), List.of("No MedicationDispense resources found in FHIR R4 Bundle."));

        Facility fac = defaultFacility == null ? DEFAULT_FACILITY : defaultFacility;
        List<Record> out = new ArrayList<>();
        for (int idx = 0; idx < dispenses.size(); idx++) {
            JsonNode d = dispenses.get(idx);
            String subj = s(get(d.get("subject"), "reference"), "");
            JsonNode patient = patientByRef.get(subj);
            if (patient == null && subj.isEmpty()) patient = fallbackPatient;
            JsonNode cond = conditionBySubject.get(subj);
            if (cond == null && (subj.isEmpty() || conditionBySubject.isEmpty())) cond = fallbackCondition;
            JsonNode nameObj = first(get(patient, "name"));
            String given = "";
            if (nameObj != null && nameObj.get("given") != null && nameObj.get("given").isArray()) { List<String> g = new ArrayList<>(); nameObj.get("given").forEach(x -> g.add(x.asString(""))); given = String.join(" ", g); }
            String family = s(get(nameObj, "family"), "");
            String text = s(get(nameObj, "text"), "");
            String pid = s(get(patient, "id"), "");
            String name = !text.isEmpty() ? text : (given + " " + family).trim();
            if (name.isEmpty()) name = "FHIR Patient " + (pid.isEmpty() ? String.valueOf(idx + 1) : pid);
            JsonNode telecom = first(get(patient, "telecom")), addr = first(get(patient, "address"));
            JsonNode medConcept = d.get("medicationCodeableConcept");
            JsonNode medCoding = first(get(medConcept, "coding"));
            String atc = s(get(medCoding, "code"), "N02BE01");
            String medName = !s(get(medConcept, "text"), "").isEmpty() ? s(get(medConcept, "text"), "") : s(get(medCoding, "display"), "Essential Medicine");
            JsonNode condCoding = first(get(get(cond, "code"), "coding"));
            JsonNode qty = d.get("quantity"), days = d.get("daysSupply");
            double q = num(get(qty, "value"), 10);
            String g = s(get(patient, "gender"), "other");
            String gender = g.equals("male") || g.equals("female") ? g : "other";
            String extId = s(d.get("id"), "");
            if (extId.isEmpty()) extId = s(get(first(d.get("identifier")), "value"), "");
            extId = extId.trim();
            BigDecimal total = unitPrice == null ? null : unitPrice.multiply(BigDecimal.valueOf(q));
            String patientId = pid.isEmpty() ? fallbackPatientId.get() : pid;
            out.add(new Record(fac.id(), fac.name(), fac.code(), s(get(addr, "state"), fac.region()), patientId, name, s(get(patient, "birthDate"), "1990-01-01"), gender, s(get(telecom, "value"), "+237 670 00 00 00"),
                    "FHIR-" + (pid.isEmpty() ? "EXT-" + idx : pid), "FHIR-CLN-" + (pid.isEmpty() ? String.valueOf(idx + 1) : pid), s(get(addr, "city"), "Partner Catchment"), s(get(addr, "district"), fac.region()), "fhir-ext-doc",
                    "Partner Pharmacy FHIR Clinician", "pharmacist", medName, s(get(medCoding, "display"), medName), atc, drugCategory(atc), "tablet", s(get(first(d.get("dosageInstruction")), "text"), "1 tab BID"), "BID",
                    (int) num(get(days, "value"), 5), q, s(get(qty, "unit"), "tablets"), "2028-12-31", s(get(condCoding, "code"), "R69"), s(get(condCoding, "display"), "FHIR Imported Clinical Indication"), unitPrice, total, "momo",
                    extId.isEmpty() ? null : fac.id() + "::" + extId));
        }
        return new Result0(out).asParsed();
    }

    private record Result0(List<Record> r) { Parsed asParsed() { return new Parsed(r, List.of()); } }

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
