package com.opeshealth.research_ctms.domain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * THE parser of an inbound HL7 FHIR R4 Bundle of MedicationDispense resources (port of {@code clinicalDeidentifier.parseFhirR4BundleToIngestions}). It does the part both ingest paths share: the Bundle-level checks and
 * their messages, the Patient / Condition linking by {@code subject.reference} (first Patient / Condition as fallback when the dispense names no subject) and the extraction of every field as it is in the bundle, or null
 * when it is absent. It invents nothing and decides nothing: what to do with an absent field is the caller's policy ({@link PharmacyIngest} applies the TypeScript defaults that are not invented clinical values and keeps
 * the identified demographics; {@link FhirDispenseIngest} refuses the bundle). Pure: no clock, no random, no I/O.
 *
 * <p>The two callers were written separately (D1651) and disagree on a few inputs that no test settles. Those are kept exactly as each was, selected by {@link Dialect}; see D1656.
 */
public final class FhirDispenseBundle {
    private FhirDispenseBundle() {}

    /** How a JSON value that is not a non-empty string is read, and whether a JSON array passes the payload type check. Owner decision pending (D1656): one of the two should go. */
    public enum Dialect {
        /** Module 81 ({@link PharmacyIngest}, PR #231): only null and "" are absent; any other value is its JSON text (0 is "0", false is "false", 5.0 is "5.0"). An array payload is "not an object". */
        JSON_TEXT,
        /** Module 86 ({@link FhirDispenseIngest}): JavaScript truthiness, as in the TypeScript: 0, NaN and false are absent too; an integral double prints without ".0". An array payload passes the type check (typeof 'object'). */
        JS_TRUTHY;

        /** The value as a string, or null when it is absent in this dialect. */
        public String str(JsonNode n) {
            if (n == null || n.isMissingNode() || n.isNull()) return null;
            if (n.isString()) return n.asString().isEmpty() ? null : n.asString();
            if (this == JSON_TEXT) return n.toString();
            if (n.isBoolean()) return n.booleanValue() ? "true" : null;
            if (n.isNumber()) {
                double d = n.doubleValue();
                if (d == 0 || Double.isNaN(d)) return null;
                if (n.isDouble() && d == Math.rint(d) && !Double.isInfinite(d)) return String.valueOf((long) d);
                return String.valueOf(n.numberValue());
            }
            return String.valueOf(plain(n));
        }

        public String str(JsonNode n, String fallback) { String v = str(n); return v == null ? fallback : v; }
    }

    /** Java rendering of a container, as {@code String.valueOf} of the Map / List the module 86 parser used to receive. */
    private static Object plain(JsonNode n) {
        if (n.isObject()) { Map<String, Object> m = new LinkedHashMap<>(); for (String k : n.propertyNames()) m.put(k, plain(n.get(k))); return m; }
        if (n.isArray()) { List<Object> l = new ArrayList<>(); for (JsonNode x : n) l.add(plain(x)); return l; }
        if (n.isNull()) return null;
        if (n.isString()) return n.asString();
        if (n.isBoolean()) return n.booleanValue();
        if (n.isNumber()) return n.numberValue();
        return n.toString();
    }

    /**
     * One MedicationDispense with its linked Patient and Condition. Every String is null when absent (per the dialect); numbers are null when absent, zero, not a number or not finite-parsable. {@code externalId} is trimmed
     * and never null ("" when the dispense has neither id nor identifier). {@code patient} and {@code address} are the raw nodes (null when unresolved) for a caller that keeps identified demographics.
     */
    public record Row(int index, JsonNode patient, JsonNode address, String patientId, String birthDate, String gender, String addressState, String atcCode, String medicationText, String medicationDisplay, Double quantity,
                      String unit, Double daysSupply, String dosageText, String indicationCode, String indicationDisplay, String externalId) {}

    public record Parsed(List<Row> rows, List<String> errors) {}

    public static String drugCategory(String atc) {
        if (atc.startsWith("P01")) return "antimalarial";
        if (atc.startsWith("J01")) return "antibiotic";
        if (atc.startsWith("J05")) return "antiretroviral";
        if (atc.startsWith("C")) return "antihypertensive";
        if (atc.startsWith("A10")) return "antidiabetic";
        return "analgesic";
    }

    /** First element of an array, or null. */
    public static JsonNode first(JsonNode arr) { return arr != null && arr.isArray() && arr.size() > 0 ? arr.get(0) : null; }

    /** Null-safe field access (null for a non-object). */
    public static JsonNode get(JsonNode n, String f) { return n == null ? null : n.get(f); }

    /** JavaScript {@code Number(x)} for a JSON number or numeric string; null when absent, zero, NaN or not a number (the callers treat all of those as "no value"). */
    private static Double number(JsonNode n) {
        if (n == null || n.isNull() || n.isMissingNode()) return null;
        double v;
        if (n.isNumber()) v = n.asDouble();
        else if (n.isString()) { try { v = Double.parseDouble(n.asString().trim()); } catch (NumberFormatException e) { return null; } }
        else return null;
        return v == 0 || Double.isNaN(v) ? null : v;
    }

    public static Parsed parse(JsonNode payload, Dialect dialect) {
        boolean typeOk = payload != null && (payload.isObject() || (dialect == Dialect.JS_TRUTHY && payload.isArray()));
        if (!typeOk) return new Parsed(List.of(), List.of("Payload must be a valid JSON FHIR R4 Bundle object."));
        List<String> errors = new ArrayList<>();
        JsonNode rt = payload.get("resourceType");
        if (rt == null || !rt.isString() || !"Bundle".equals(rt.asString())) errors.add("Expected resourceType 'Bundle', got '" + dialect.str(rt, "undefined") + "'.");
        JsonNode entries = payload.get("entry");
        if (entries == null || !entries.isArray() || entries.size() == 0) errors.add("FHIR R4 Bundle must contain a non-empty entry array.");
        if (!errors.isEmpty()) return new Parsed(List.of(), errors);

        Map<String, JsonNode> patientByRef = new HashMap<>(), conditionBySubject = new HashMap<>();
        JsonNode fallbackPatient = null, fallbackCondition = null;
        List<JsonNode> dispenses = new ArrayList<>();
        for (JsonNode e : entries) {
            JsonNode res = e.get("resource");
            if (res == null || !res.isObject()) continue;
            JsonNode typeNode = res.get("resourceType");
            String type = typeNode != null && typeNode.isString() ? typeNode.asString() : "";
            if (type.equals("Patient")) {
                if (fallbackPatient == null) fallbackPatient = res;
                String id = dialect.str(res.get("id"));
                if (id != null) { patientByRef.put("Patient/" + id, res); patientByRef.put(id, res); }
            } else if (type.equals("Condition")) {
                if (fallbackCondition == null) fallbackCondition = res;
                String ref = dialect.str(get(res.get("subject"), "reference"));
                if (ref != null) conditionBySubject.put(ref, res);
            } else if (type.equals("MedicationDispense")) dispenses.add(res);
        }
        if (dispenses.isEmpty()) return new Parsed(List.of(), List.of("No MedicationDispense resources found in FHIR R4 Bundle."));

        List<Row> out = new ArrayList<>();
        for (int idx = 0; idx < dispenses.size(); idx++) {
            JsonNode d = dispenses.get(idx);
            String subj = dialect.str(get(d.get("subject"), "reference"), "");
            JsonNode patient = patientByRef.get(subj);
            if (patient == null && subj.isEmpty()) patient = fallbackPatient;
            JsonNode cond = conditionBySubject.get(subj);
            if (cond == null && (subj.isEmpty() || conditionBySubject.isEmpty())) cond = fallbackCondition;
            JsonNode addr = first(get(patient, "address"));
            JsonNode medConcept = d.get("medicationCodeableConcept");
            JsonNode medCoding = first(get(medConcept, "coding"));
            JsonNode condCoding = first(get(get(cond, "code"), "coding"));
            JsonNode qty = d.get("quantity");
            String extId = dialect.str(d.get("id"));
            if (extId == null) extId = dialect.str(get(first(d.get("identifier")), "value"), "");
            out.add(new Row(idx, patient, addr, dialect.str(get(patient, "id")), dialect.str(get(patient, "birthDate")), dialect.str(get(patient, "gender")), dialect.str(get(addr, "state")),
                    dialect.str(get(medCoding, "code")), dialect.str(get(medConcept, "text")), dialect.str(get(medCoding, "display")), number(get(qty, "value")), dialect.str(get(qty, "unit")),
                    number(get(d.get("daysSupply"), "value")), dialect.str(get(first(d.get("dosageInstruction")), "text")), dialect.str(get(condCoding, "code")), dialect.str(get(condCoding, "display")), extId.trim()));
        }
        return new Parsed(List.copyOf(out), List.of());
    }
}
