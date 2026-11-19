package com.opeshealth.research_ctms.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Renders RELEASED (already de-identified and k-anonymised) research records as a FHIR R4 Bundle of type {@code collection}. Pure.
 *
 * <p>Patient: the study pseudonym is the only identifier (the resource id); there is no name, address, telecom, identifier or birthDate. The 5-year age band and the generalised
 * region are carried as extensions, never as a birth date or an address. MedicationDispense is emitted only for records that came from the stored pharmacy dispensations (they carry
 * {@code recordToken}); the dispensing instant is not emitted (only the quarter, as an extension). No other resource type is produced: a dataset without a Java source never reaches this class.
 */
public final class ResearchFhirBundle {
    private ResearchFhirBundle() {}

    public static final String EXT_AGE_BAND = "urn:opes:fhir:research:age-band";
    public static final String EXT_REGION = "urn:opes:fhir:research:region";
    public static final String EXT_QUARTER = "urn:opes:fhir:research:dispensation-quarter";
    public static final String ATC_SYSTEM = "http://www.whocc.no/atc";

    /** FHIR AdministrativeGender; anything else (including the k-anonymity generalisation "ALL") is "unknown". */
    static String gender(Object g) {
        if (g == null) return "unknown";
        return switch (String.valueOf(g).trim().toLowerCase(java.util.Locale.ROOT)) {
            case "male", "m" -> "male";
            case "female", "f" -> "female";
            case "other" -> "other";
            default -> "unknown";
        };
    }

    private static Map<String, Object> ext(String url, Object value) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("url", url);
        e.put("valueString", String.valueOf(value));
        return e;
    }

    private static String subject(Map<String, Object> r) {
        Object s = r.get("pseudonymPatientToken");
        if (s == null) s = r.get("researchSubjectToken");
        return s == null ? null : String.valueOf(s);
    }

    private static Map<String, Object> patient(String id, Map<String, Object> r) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("resourceType", "Patient");
        p.put("id", id);
        List<Map<String, Object>> ext = new ArrayList<>();
        if (r.get("ageBand") != null) ext.add(ext(EXT_AGE_BAND, r.get("ageBand")));
        Object region = r.get("region") != null ? r.get("region") : r.get("patientRegion");
        if (region != null) ext.add(ext(EXT_REGION, region));
        if (!ext.isEmpty()) p.put("extension", ext);
        p.put("gender", gender(r.get("gender")));
        return p;
    }

    private static Map<String, Object> dispense(Map<String, Object> r, String patientId) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("resourceType", "MedicationDispense");
        d.put("id", String.valueOf(r.get("recordToken")));
        if (r.get("dispensationQuarter") != null) d.put("extension", List.of(ext(EXT_QUARTER, r.get("dispensationQuarter"))));
        d.put("status", "completed");
        Map<String, Object> med = new LinkedHashMap<>();
        if (r.get("atcCode") != null && !String.valueOf(r.get("atcCode")).isBlank()) med.put("coding", List.of(Map.of("system", ATC_SYSTEM, "code", String.valueOf(r.get("atcCode")))));
        Object name = r.get("genericName") != null ? r.get("genericName") : r.get("medicationName");
        if (name != null) med.put("text", String.valueOf(name));
        d.put("medicationCodeableConcept", med);
        d.put("subject", Map.of("reference", "Patient/" + patientId));
        if (r.get("quantityDispensed") instanceof Number q) {
            Map<String, Object> qty = new LinkedHashMap<>();
            qty.put("value", q);
            if (r.get("unit") != null) qty.put("unit", String.valueOf(r.get("unit")));
            d.put("quantity", qty);
        }
        if (r.get("durationDays") instanceof Number days) d.put("daysSupply", Map.of("value", days, "unit", "days", "system", "http://unitsofmeasure.org", "code", "d"));
        return d;
    }

    /** {@code bundleId}: the job id (carries no patient data). */
    public static Map<String, Object> render(String bundleId, Instant at, List<Map<String, Object>> released) {
        List<Map<String, Object>> entries = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Map<String, Object> r : released) {
            String pid = subject(r);
            if (pid == null) throw new IllegalArgumentException("a released record has no study pseudonym");
            if (seen.add(pid)) entries.add(Map.of("resource", patient(pid, r)));
            if (r.get("recordToken") != null) entries.add(Map.of("resource", dispense(r, pid)));
        }
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("resourceType", "Bundle");
        b.put("id", bundleId);
        b.put("meta", Map.of("security", List.of(Map.of("system", "http://terminology.hl7.org/CodeSystem/v3-ObservationValue", "code", "PSEUDED", "display", "pseudonymized"))));
        b.put("type", "collection");
        b.put("timestamp", at.toString());
        b.put("entry", entries);
        return b;
    }
}
