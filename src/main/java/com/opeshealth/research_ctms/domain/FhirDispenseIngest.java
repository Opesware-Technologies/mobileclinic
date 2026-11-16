package com.opeshealth.research_ctms.domain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Module 86 FHIR R4 ingest (BR-021): parses an inbound Bundle into normalised MedicationDispense rows. Port of {@code clinicalDeidentifier.parseFhirR4BundleToIngestions} (clinicalDeidentifierService.ts:3825): the
 * Bundle-level checks and messages, the Patient / Condition linking by {@code subject.reference} (with the first Patient / Condition as fallback when the dispense names no subject), the ATC to drug-category
 * inference and the external key {@code facility::id} used for idempotent de-duplication are identical.
 *
 * <p>Differences from the TypeScript (each an invented value there, D1650): a missing patient id, medication code or name, quantity or birth date is NEVER replaced by a made-up default ('fhir-pt-&lt;clock&gt;',
 * 'N02BE01' paracetamol, 'Essential Medicine', 10 units, 1990-01-01); a dispense that lacks the fields a de-identified record needs is an ERROR (the whole bundle goes to the dead-letter queue, as in the TypeScript for
 * any error). Identified demographics (name, phone, address lines) are not read at all: nothing downstream needs them. Pure: no clock, no random, no I/O.
 */
public final class FhirDispenseIngest {
    private FhirDispenseIngest() {}

    /** One normalised dispensation. {@code externalKey} is null when the dispense has neither id nor identifier (it is then never de-duplicated, as in the TypeScript). */
    public record Dispense(String externalKey, String patientRef, String dateOfBirth, String gender, String region, String medicationName, String genericName, String atcCode, String drugCategory,
                           String dosageText, double quantity, String unit, Integer daysSupply, String indicationIcd10, String indicationDescription) {}

    public record Parsed(List<Dispense> records, List<String> errors) {}

    public static String drugCategory(String atc) {
        if (atc.startsWith("P01")) return "antimalarial";
        if (atc.startsWith("J01")) return "antibiotic";
        if (atc.startsWith("J05")) return "antiretroviral";
        if (atc.startsWith("C")) return "antihypertensive";
        if (atc.startsWith("A10")) return "antidiabetic";
        return "analgesic";
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) { return o instanceof Map<?, ?> m ? (Map<String, Object>) m : null; }

    private static Map<String, Object> first(Object o) {
        return o instanceof List<?> l && !l.isEmpty() ? map(l.get(0)) : null;
    }

    private static Map<String, Object> orEmpty(Map<String, Object> m) { return m == null ? Map.of() : m; }

    /** JavaScript truthiness of a JSON value. */
    private static boolean truthy(Object v) {
        if (v == null) return false;
        if (v instanceof String s) return !s.isEmpty();
        if (v instanceof Number n) return n.doubleValue() != 0 && !Double.isNaN(n.doubleValue());
        if (v instanceof Boolean b) return b;
        return true;
    }

    /** {@code String(v || fallback)} */
    private static String str(Object v, String fallback) { return truthy(v) ? js(v) : fallback; }

    private static String js(Object v) {
        if (v instanceof Double d && d == Math.rint(d) && !Double.isInfinite(d)) return String.valueOf(d.longValue());
        return String.valueOf(v);
    }

    private static String strOrNull(Object v) { return truthy(v) ? js(v) : null; }

    private static Double number(Object v) {
        if (!truthy(v)) return null;
        if (v instanceof Number n) return n.doubleValue();
        try { return Double.valueOf(js(v).trim()); } catch (NumberFormatException e) { return null; }
    }

    public static Parsed parse(Object rawPayload, String facilityId) {
        if (facilityId == null || facilityId.isBlank()) throw new IllegalArgumentException("facilityId is required");
        return parse(rawPayload, facilityId, null);
    }

    public static Parsed parse(Object rawPayload, String facilityId, String facilityRegion) {
        if (!(rawPayload instanceof Map<?, ?>) && !(rawPayload instanceof List<?>)) return new Parsed(List.of(), List.of("Payload must be a valid JSON FHIR R4 Bundle object."));
        Map<String, Object> bundle = orEmpty(map(rawPayload));
        List<String> errors = new ArrayList<>();
        if (!"Bundle".equals(bundle.get("resourceType"))) errors.add("Expected resourceType 'Bundle', got '" + str(bundle.get("resourceType"), "undefined") + "'.");
        if (!(bundle.get("entry") instanceof List<?> entries) || entries.isEmpty()) errors.add("FHIR R4 Bundle must contain a non-empty entry array.");
        if (!errors.isEmpty()) return new Parsed(List.of(), errors);

        Map<String, Map<String, Object>> patientByRef = new HashMap<>();
        Map<String, Map<String, Object>> conditionBySubject = new HashMap<>();
        Map<String, Object> fallbackPatient = null;
        Map<String, Object> fallbackCondition = null;
        List<Map<String, Object>> dispenses = new ArrayList<>();
        for (Object e : (List<?>) bundle.get("entry")) {
            Map<String, Object> res = map(map(e) == null ? null : map(e).get("resource"));
            if (res == null) continue;
            Object type = res.get("resourceType");
            if ("Patient".equals(type)) {
                if (fallbackPatient == null) fallbackPatient = res;
                if (truthy(res.get("id"))) { patientByRef.put("Patient/" + js(res.get("id")), res); patientByRef.put(js(res.get("id")), res); }
            } else if ("Condition".equals(type)) {
                if (fallbackCondition == null) fallbackCondition = res;
                String subj = str(orEmpty(map(res.get("subject"))).get("reference"), "");
                if (!subj.isEmpty()) conditionBySubject.put(subj, res);
            } else if ("MedicationDispense".equals(type)) {
                dispenses.add(res);
            }
        }
        if (dispenses.isEmpty()) return new Parsed(List.of(), List.of("No MedicationDispense resources found in FHIR R4 Bundle."));

        List<Dispense> out = new ArrayList<>();
        for (int idx = 0; idx < dispenses.size(); idx++) {
            Map<String, Object> disp = dispenses.get(idx);
            String subj = str(orEmpty(map(disp.get("subject"))).get("reference"), "");
            Map<String, Object> patient = patientByRef.get(subj);
            if (patient == null && subj.isEmpty()) patient = fallbackPatient;
            if (patient == null) patient = Map.of();
            Map<String, Object> condition = conditionBySubject.get(subj);
            if (condition == null && (subj.isEmpty() || conditionBySubject.isEmpty())) condition = fallbackCondition;
            if (condition == null) condition = Map.of();

            Map<String, Object> addr = first(patient.get("address"));
            Map<String, Object> medConcept = orEmpty(map(disp.get("medicationCodeableConcept")));
            Map<String, Object> medCoding = first(medConcept.get("coding"));
            Map<String, Object> condConcept = orEmpty(map(condition.get("code")));
            Map<String, Object> condCoding = first(condConcept.get("coding"));
            Map<String, Object> qty = orEmpty(map(disp.get("quantity")));
            Map<String, Object> days = orEmpty(map(disp.get("daysSupply")));
            Map<String, Object> dosage = first(disp.get("dosageInstruction"));
            Map<String, Object> ident = first(disp.get("identifier"));

            String where = "MedicationDispense[" + idx + "]: ";
            String patientRef = strOrNull(patient.get("id"));
            String atc = strOrNull(orEmpty(medCoding).get("code"));
            String medName = strOrNull(medConcept.get("text")) != null ? strOrNull(medConcept.get("text")) : strOrNull(orEmpty(medCoding).get("display"));
            Double qv = number(qty.get("value"));
            if (patientRef == null) errors.add(where + "subject must resolve to a Patient with an id.");
            if (atc == null) errors.add(where + "medicationCodeableConcept.coding[0].code (ATC) is required.");
            if (medName == null) errors.add(where + "medication text or coding display is required.");
            if (qv == null || qv <= 0) errors.add(where + "quantity.value must be a positive number.");
            if (!errors.isEmpty() && (patientRef == null || atc == null || medName == null || qv == null || qv <= 0)) continue;

            String gRaw = str(patient.get("gender"), "other");
            String gender = gRaw.equals("male") || gRaw.equals("female") ? gRaw : "other";
            String extId = str(disp.get("id"), str(orEmpty(ident).get("value"), "")).trim();
            Double d = number(days.get("value"));
            out.add(new Dispense(extId.isEmpty() ? null : facilityId + "::" + extId, patientRef, strOrNull(patient.get("birthDate")), gender,
                    str(orEmpty(addr).get("state"), facilityRegion), medName, strOrNull(orEmpty(medCoding).get("display")) != null ? strOrNull(orEmpty(medCoding).get("display")) : medName,
                    atc, drugCategory(atc), strOrNull(orEmpty(dosage).get("text")), qv, strOrNull(qty.get("unit")), d == null ? null : (int) Math.round(d),
                    strOrNull(orEmpty(condCoding).get("code")), strOrNull(orEmpty(condCoding).get("display"))));
        }
        return errors.isEmpty() ? new Parsed(List.copyOf(out), List.of()) : new Parsed(List.of(), List.copyOf(errors));
    }
}
