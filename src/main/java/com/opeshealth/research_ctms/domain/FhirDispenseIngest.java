package com.opeshealth.research_ctms.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * THE parser of an inbound HL7 FHIR R4 Bundle of MedicationDispense resources, used by both ingest paths (module 86 {@code FhirIngestService} and module 81 {@link PharmacyIngest}). Owner decision 2026-11-16 (D1658):
 * FHIR R4 strict validation. A server validates and refuses; it never invents or coerces data.
 *
 * <ul>
 * <li>The payload must be a JSON object with {@code resourceType} "Bundle" and a non-empty {@code entry} array. An array or any other JSON value is refused.</li>
 * <li>FHIR string-typed elements (id, code, reference, display, text, unit, birthDate, gender) must be JSON strings, non-empty (FHIR forbids empty strings) and within the stored length. A number or boolean there is
 * invalid; nothing is coerced. FHIR decimals (quantity, daysSupply) must be JSON numbers; a numeric string is refused.</li>
 * <li>Required for a dispensation: {@code subject.reference} resolving to a Patient with an id in the same bundle, {@code medicationCodeableConcept.coding[0].code}, a medication name (text or coding display) and
 * {@code quantity.value}. A missing one is an error; there are no defaults (the TypeScript's 'fhir-pt-&lt;clock&gt;', 'N02BE01', 'Essential Medicine', 10 units, 1990-01-01, 5 days, '1 tab BID', 'tablets' are not ported).</li>
 * <li>{@code quantity.value}: greater than 0, at most 9 integer and 3 decimal digits (what numeric(12,3) holds exactly). {@code daysSupply.value}: optional; a whole number from 0 to {@value #MAX_DAYS_SUPPLY}
 * (the column is an integer: a fractional value is refused, neither truncated nor rounded).</li>
 * <li>A Condition is linked only by its own {@code subject.reference}; with none the indication is absent (null). No ICD-10 R69, no first-Patient or first-Condition fallback.</li>
 * </ul>
 *
 * <p>Any error refuses the whole bundle (the caller dead-letters it with the reasons). Identified demographics (name, phone, address lines) are not read. Kept from the TypeScript, each a derivation and not an invented
 * value: the external key {@code facility::id} for idempotent de-duplication, the ATC to drug-category grouping, the coding display (or else the medication text) as generic name, the facility region when the patient
 * address has no state, and the facility region when the address has no state. Gender is the FHIR administrative-gender code as sent, "unknown" when absent (D1659). Pure: no clock, no random, no I/O.
 */
public final class FhirDispenseIngest {
    private FhirDispenseIngest() {}

    public static final int MAX_DAYS_SUPPLY = 36_500;
    /** numeric(12,3): 9 integer digits. */
    private static final BigDecimal QUANTITY_LIMIT = new BigDecimal("1000000000");
    private static final Pattern FHIR_ID = Pattern.compile("[A-Za-z0-9\\-.]{1,64}");
    private static final Pattern FHIR_DATE = Pattern.compile("\\d{4}(-(0[1-9]|1[0-2])(-(0[1-9]|[12]\\d|3[01]))?)?");
    private static final Set<String> FHIR_GENDER = Set.of("male", "female", "other", "unknown");
    private static final int MAX_ERRORS = 100;

    /** One validated dispensation. {@code externalKey} is null when the dispense has neither id nor identifier (it is then never de-duplicated). {@code daysSupply}, {@code dateOfBirth}, {@code dosageText}, {@code unit} and the indication are null when absent. */
    public record Dispense(String externalKey, String patientRef, String dateOfBirth, String gender, String region, String medicationName, String genericName, String atcCode, String drugCategory,
                           String dosageText, double quantity, String unit, Integer daysSupply, String indicationIcd10, String indicationDescription) {}

    public record Parsed(List<Dispense> records, List<String> errors) {}

    /** Drug category of an ATC code outside the groups below. */
    public static final String UNCLASSIFIED = "unclassified";

    public static String drugCategory(String atc) {
        if (atc.startsWith("P01")) return "antimalarial";
        if (atc.startsWith("J01")) return "antibiotic";
        if (atc.startsWith("J05")) return "antiretroviral";
        if (atc.startsWith("C")) return "antihypertensive";
        if (atc.startsWith("A10")) return "antidiabetic";
        if (atc.startsWith("N02")) return "analgesic";      // WHO ATC N02 = ANALGESICS
        return UNCLASSIFIED;                                 // D1659: never guessed (the TypeScript filed every other code as "analgesic")
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public static Parsed parse(Object rawPayload, String facilityId) { return parse(rawPayload, facilityId, null); }

    // ---- typed readers: absent => null, wrong JSON type or out of bounds => an error and INVALID ------------------------------------------------------------------------------------------------
    /** Identity sentinel: the element is present but invalid (its error is already recorded), so "is required" is not reported on top. */
    @SuppressWarnings("StringOperationCanBeSimplified")
    private static final String INVALID = new String("invalid");

    private static boolean absent(JsonNode n) { return n == null || n.isMissingNode() || n.isNull(); }

    private static JsonNode object(JsonNode parent, String field, String path, Set<String> errors) {
        JsonNode n = parent == null ? null : parent.get(field);
        if (absent(n)) return null;
        if (!n.isObject()) { errors.add(path + " must be a JSON object."); return null; }
        return n;
    }

    /** First element of a FHIR repeating element. */
    private static JsonNode first(JsonNode parent, String field, String path, Set<String> errors) {
        JsonNode n = parent == null ? null : parent.get(field);
        if (absent(n)) return null;
        if (!n.isArray()) { errors.add(path + " must be a JSON array."); return null; }
        if (n.size() == 0) return null;
        if (!n.get(0).isObject()) { errors.add(path + "[0] must be a JSON object."); return null; }
        return n.get(0);
    }

    private static String string(JsonNode parent, String field, String path, int max, Set<String> errors) {
        JsonNode n = parent == null ? null : parent.get(field);
        if (absent(n)) return null;
        if (!n.isString()) { errors.add(path + " must be a JSON string."); return INVALID; }
        String v = n.asString();
        if (v.isBlank()) { errors.add(path + " must not be empty."); return INVALID; }
        if (v.length() > max) { errors.add(path + " must be at most " + max + " characters."); return INVALID; }
        return v;
    }

    private static String id(JsonNode parent, String path, Set<String> errors) {
        String v = string(parent, "id", path, 64, errors);
        if (v != null && v != INVALID && !FHIR_ID.matcher(v).matches()) { errors.add(path + " must be a FHIR id (letters, digits, '-' and '.', at most 64 characters)."); return INVALID; }
        return v;
    }

    private static BigDecimal decimal(JsonNode parent, String path, Set<String> errors) {
        JsonNode n = parent == null ? null : parent.get("value");
        if (absent(n)) return null;
        if (!n.isNumber() || (n.isFloatingPointNumber() && !Double.isFinite(n.doubleValue()))) { errors.add(path + " must be a JSON number."); return BigDecimal.ONE.negate(); }
        return n.decimalValue();
    }

    /** True when the element is a finite JSON number (its value can be range-checked); false when {@link #decimal} already reported it. */
    private static boolean finiteNumber(JsonNode n) { return n != null && n.isNumber() && (!n.isFloatingPointNumber() || Double.isFinite(n.doubleValue())); }

    private static String ok(String v) { return v == INVALID ? null : v; }

    /**
     * {@code rawPayload} is the JSON tree as plain Java (Map / List / scalars) or a {@link JsonNode}. {@code facilityId} (required) prefixes the external key; {@code facilityRegion} (may be null) is the region of a
     * patient whose address has no state.
     */
    public static Parsed parse(Object rawPayload, String facilityId, String facilityRegion) {
        if (facilityId == null || facilityId.isBlank()) throw new IllegalArgumentException("facilityId is required");
        JsonNode payload = rawPayload instanceof JsonNode n ? n : rawPayload == null ? null : JSON.valueToTree(rawPayload);
        if (payload == null || !payload.isObject()) return new Parsed(List.of(), List.of("Payload must be a valid JSON FHIR R4 Bundle object."));
        Set<String> errors = new LinkedHashSet<>();
        JsonNode rt = payload.get("resourceType");
        if (rt == null || !rt.isString() || !"Bundle".equals(rt.asString()))
            errors.add("Expected resourceType 'Bundle', got '" + (absent(rt) ? "undefined" : rt.isString() ? rt.asString() : "a non-string value") + "'.");
        JsonNode entries = payload.get("entry");
        if (entries == null || !entries.isArray() || entries.size() == 0) errors.add("FHIR R4 Bundle must contain a non-empty entry array.");
        if (!errors.isEmpty()) return new Parsed(List.of(), List.copyOf(errors));

        Map<String, JsonNode> patientByRef = new HashMap<>(), conditionBySubject = new HashMap<>();
        List<JsonNode> dispenses = new ArrayList<>();
        int i = -1;
        for (JsonNode e : entries) {
            String at = "entry[" + (++i) + "]";
            if (!e.isObject()) { errors.add(at + " must be a JSON object."); continue; }
            JsonNode res = object(e, "resource", at + ".resource", errors);
            if (res == null) continue;      // an entry without a resource carries nothing to ingest
            String type = ok(string(res, "resourceType", at + ".resource.resourceType", 64, errors));
            if (type == null) { if (absent(res.get("resourceType"))) errors.add(at + ".resource.resourceType is required."); continue; }
            switch (type) {
                case "Patient" -> {
                    String pid = ok(id(res, at + ".resource.id", errors));
                    if (pid != null) { patientByRef.put("Patient/" + pid, res); patientByRef.put(pid, res); }
                }
                case "Condition" -> {
                    String ref = ok(string(object(res, "subject", at + ".resource.subject", errors), "reference", at + ".resource.subject.reference", 200, errors));
                    if (ref != null) conditionBySubject.putIfAbsent(ref, res);
                }
                case "MedicationDispense" -> dispenses.add(res);
                default -> { }             // other resource types are not ingested
            }
        }
        if (dispenses.isEmpty()) {
            if (errors.isEmpty()) errors.add("No MedicationDispense resources found in FHIR R4 Bundle.");
            return new Parsed(List.of(), capped(errors));
        }

        List<Dispense> out = new ArrayList<>();
        for (int idx = 0; idx < dispenses.size(); idx++) {
            JsonNode d = dispenses.get(idx);
            String where = "MedicationDispense[" + idx + "]";
            int before = errors.size();

            String subj = string(object(d, "subject", where + ".subject", errors), "reference", where + ".subject.reference", 200, errors);
            JsonNode patient = subj == null || subj == INVALID ? null : patientByRef.get(subj);
            if (subj != INVALID && patient == null) errors.add(where + ": subject must resolve to a Patient with an id.");
            JsonNode cond = subj == null || subj == INVALID ? null : conditionBySubject.get(subj);

            JsonNode medConcept = object(d, "medicationCodeableConcept", where + ".medicationCodeableConcept", errors);
            JsonNode medCoding = first(medConcept, "coding", where + ".medicationCodeableConcept.coding", errors);
            String atc = string(medCoding, "code", where + ".medicationCodeableConcept.coding[0].code", 20, errors);
            if (atc == null) errors.add(where + ": medicationCodeableConcept.coding[0].code (ATC) is required.");
            String medText = string(medConcept, "text", where + ".medicationCodeableConcept.text", 300, errors);
            String medDisplay = string(medCoding, "display", where + ".medicationCodeableConcept.coding[0].display", 300, errors);
            if (medText == null && medDisplay == null) errors.add(where + ": medication text or coding display is required.");

            JsonNode qty = object(d, "quantity", where + ".quantity", errors);
            BigDecimal q = decimal(qty, where + ".quantity.value", errors);
            if (q == null) errors.add(where + ": quantity.value must be a positive number.");
            else if (q.signum() >= 0 && (q.signum() == 0 || q.compareTo(QUANTITY_LIMIT) >= 0 || q.stripTrailingZeros().scale() > 3))
                errors.add(where + ": quantity.value must be greater than 0, with at most 9 integer and 3 decimal digits.");
            else if (q.signum() < 0 && finiteNumber(d.path("quantity").path("value"))) errors.add(where + ": quantity.value must be a positive number.");
            String unit = string(qty, "unit", where + ".quantity.unit", 40, errors);

            BigDecimal days = decimal(object(d, "daysSupply", where + ".daysSupply", errors), where + ".daysSupply.value", errors);
            Integer daysSupply = null;
            if (days != null) {
                boolean whole = days.signum() >= 0 && days.stripTrailingZeros().scale() <= 0 && days.compareTo(BigDecimal.valueOf(MAX_DAYS_SUPPLY)) <= 0;
                if (whole) daysSupply = days.intValueExact();
                else if (finiteNumber(d.path("daysSupply").path("value"))) errors.add(where + ": daysSupply.value must be a whole number from 0 to " + MAX_DAYS_SUPPLY + " (a fractional value is refused, not rounded).");
            }
            String dosage = string(first(d, "dosageInstruction", where + ".dosageInstruction", errors), "text", where + ".dosageInstruction[0].text", 300, errors);

            String extId = id(d, where + ".id", errors);
            if (extId == null) {
                extId = string(first(d, "identifier", where + ".identifier", errors), "value", where + ".identifier[0].value", 200, errors);
                if (extId != null && extId != INVALID) extId = extId.trim();
            }

            String birthDate = null, gender = null, state = null, patientId = null;
            if (patient != null) {
                patientId = patient.get("id").asString();
                String p = "Patient/" + patientId;
                birthDate = string(patient, "birthDate", p + ".birthDate", 10, errors);
                if (birthDate != null && birthDate != INVALID && !FHIR_DATE.matcher(birthDate).matches()) errors.add(p + ".birthDate must be a FHIR date (YYYY, YYYY-MM or YYYY-MM-DD).");
                gender = string(patient, "gender", p + ".gender", 10, errors);
                if (gender != null && gender != INVALID && !FHIR_GENDER.contains(gender)) errors.add(p + ".gender must be one of male, female, other, unknown.");
                state = string(first(patient, "address", p + ".address", errors), "state", p + ".address[0].state", 80, errors);
            }
            JsonNode condCoding = first(object(cond, "code", where + ": linked Condition.code", errors), "coding", where + ": linked Condition.code.coding", errors);
            String icd = string(condCoding, "code", where + ": linked Condition.code.coding[0].code", 20, errors);
            String icdText = string(condCoding, "display", where + ": linked Condition.code.coding[0].display", 300, errors);

            if (errors.size() > before) continue;
            String medName = medText != null ? medText : medDisplay;
            out.add(new Dispense(extId == null ? null : facilityId + "::" + extId, patientId, birthDate, gender == null ? "unknown" : gender, state != null ? state : facilityRegion, medName,
                    medDisplay != null ? medDisplay : medName, atc, drugCategory(atc), dosage, q.doubleValue(), unit, daysSupply, icd, icdText));
        }
        return errors.isEmpty() ? new Parsed(List.copyOf(out), List.of()) : new Parsed(List.of(), capped(errors));
    }

    /** A bundle of thousands of bad entries must not produce an unbounded report: the first {@value #MAX_ERRORS} reasons and a count of the rest. */
    private static List<String> capped(Set<String> errors) {
        List<String> all = List.copyOf(errors);
        if (all.size() <= MAX_ERRORS) return all;
        List<String> head = new ArrayList<>(all.subList(0, MAX_ERRORS));
        head.add((all.size() - MAX_ERRORS) + " further error(s) not listed.");
        return List.copyOf(head);
    }
}
