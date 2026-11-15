package com.opeshealth.outpatient_clinical.domain;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * FHIR R4 transaction bundle export (D592): an exact port of the TypeScript {@code generateFhirBundle(encounterId?, patientId?)} (src/db/offlineSqlEngine.ts),
 * asserted against golden vectors produced by running the TypeScript itself (scripts/generate-fhir-golden.ts, FhirBundleParityTest).
 *
 * <p>Kept verbatim from the TypeScript, and listed in docs/CLINICAL_REVIEW_TODO.md as CLINICAL-RISK items for the owner: the fallback INS
 * ({@code CM-INS-2024-<clinic-number digits>}) when the patient has none, the fixed practitioner identifier {@code CM-ONMC-4821}, the fixed visit period
 * 08:30-09:15Z on the encounter date, the address defaults ('Health District', 'Littoral', postal code 'CM-237'), the birth date derived from the age,
 * and the keyword ICD-10 mapping (palud/malaria B54, hyper I10, diab E11, else R69).
 *
 * <p>NOT ported (TypeScript demo behaviour): falling back to the first patient or first encounter when none is named, and falling back to the
 * hard-coded {@code getPatientHistoricalVitals} demo series when the encounter has no vitals. The caller must name an encounter or a patient.
 */
public final class FhirBundle {
    private FhirBundle() {}

    /** The patient fields the TypeScript reads. */
    public record Demographics(String id, String clinicNumber, String nationalHealthId, String fullName, int age, String gender, String phone, String village,
                               String region, String healthDistrict) {}

    public static final String TS_PLACEHOLDER_PRACTITIONER_ID = "CM-ONMC-4821";
    private static final DateTimeFormatter ISO_MILLIS = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);
    private static final long MS_PER_YEAR = 31_557_600_000L;   // 365.25 * 24 * 3600 * 1000, exact

    /** {@code enc} may be null (patient-only export). */
    public static Map<String, Object> build(Demographics pat, Encounter enc, Instant now) {
        String timestamp = ISO_MILLIS.format(now);
        String bundleId = "bundle-" + (enc != null ? enc.id() : "export-" + now.toEpochMilli());
        Map<String, Object> bundle = obj("resourceType", "Bundle", "id", bundleId,
                "meta", obj("lastUpdated", timestamp, "profile", List.of("http://hl7.org/fhir/StructureDefinition/Bundle"),
                        "tag", List.of(obj("system", "urn:minsante:gov:cm:emr", "code", "mobile-emr-outreach", "display", "Cameroon MobileEMR Outreach Visit"))),
                "type", "transaction");
        List<Object> entry = new ArrayList<>();
        bundle.put("entry", entry);

        String ins = truthy(pat.nationalHealthId()) ? pat.nationalHealthId() : "CM-INS-2024-" + pat.clinicNumber().replaceAll("\\D", "");
        String birthDate = ISO_MILLIS.format(Instant.ofEpochMilli(now.toEpochMilli() - pat.age() * MS_PER_YEAR)).substring(0, 10);
        entry.add(obj("fullUrl", "urn:uuid:patient-" + pat.id(),
                "resource", obj("resourceType", "Patient", "id", pat.id(),
                        "identifier", List.of(obj("use", "official", "system", "urn:minsante:gov:cm:ins", "value", ins),
                                obj("use", "secondary", "system", "urn:mobileemr:clinic-number", "value", pat.clinicNumber())),
                        "active", true,
                        "name", List.of(obj("use", "official", "text", pat.fullName())),
                        "telecom", List.of(obj("system", "phone", "value", pat.phone(), "use", "mobile")),
                        "gender", pat.gender(),
                        "birthDate", birthDate,
                        "address", List.of(obj("use", "home", "line", java.util.Collections.singletonList(pat.village()),
                                "city", truthy(pat.healthDistrict()) ? pat.healthDistrict() : "Health District",
                                "state", truthy(pat.region()) ? pat.region() : "Littoral", "country", "Cameroon", "postalCode", "CM-237"))),
                "request", obj("method", "PUT", "url", "Patient/" + pat.id())));

        if (enc != null) {
            String date = enc.date().toString();
            entry.add(obj("fullUrl", "urn:uuid:encounter-" + enc.id(),
                    "resource", obj("resourceType", "Encounter", "id", enc.id(), "status", "finished",
                            "class", obj("system", "http://terminology.hl7.org/CodeSystem/v3-ActCode", "code", "AMB", "display", "Ambulatory / Mobile Outreach"),
                            "subject", obj("reference", "Patient/" + pat.id(), "display", pat.fullName()),
                            "participant", List.of(obj("individual", obj("display", enc.clinicianName(),
                                    "identifier", obj("system", "urn:minsante:gov:cm:practitioner", "value", TS_PLACEHOLDER_PRACTITIONER_ID)))),
                            "period", obj("start", date + "T08:30:00Z", "end", date + "T09:15:00Z"),
                            "reasonCode", List.of(obj("text", enc.chiefComplaint())),
                            "diagnosis", List.of(obj("condition", obj("reference", "urn:uuid:condition-" + enc.id() + "-1", "display", enc.primaryDiagnosis()),
                                    "use", obj("coding", List.of(obj("code", "AD", "display", "Admission / Primary Diagnosis")))))),
                    "request", obj("method", "POST", "url", "Encounter")));

            entry.add(obj("fullUrl", "urn:uuid:condition-" + enc.id() + "-1",
                    "resource", obj("resourceType", "Condition", "id", "cond-" + enc.id() + "-1",
                            "clinicalStatus", obj("coding", List.of(obj("code", "active", "display", "Active"))),
                            "verificationStatus", obj("coding", List.of(obj("code", "confirmed", "display", "Confirmed"))),
                            "category", List.of(obj("coding", List.of(obj("code", "encounter-diagnosis", "display", "Encounter Diagnosis")))),
                            "code", obj("coding", List.of(obj("system", "http://hl7.org/fhir/sid/icd-10", "code", icd10(enc.primaryDiagnosis()), "display", enc.primaryDiagnosis())),
                                    "text", enc.primaryDiagnosis()),
                            "subject", obj("reference", "Patient/" + pat.id())),
                    "request", obj("method", "POST", "url", "Condition")));

            VitalSigns vit = enc.vitals();
            if (vit != null && truthy(vit.systolicBp()) && truthy(vit.diastolicBp())) {
                entry.add(obj("fullUrl", "urn:uuid:obs-bp-" + enc.id(),
                        "resource", obj("resourceType", "Observation", "id", "obs-bp-" + enc.id(), "status", "final",
                                "category", List.of(obj("coding", List.of(obj("code", "vital-signs", "display", "Vital Signs")))),
                                "code", obj("coding", List.of(obj("system", "http://loinc.org", "code", "85354-9", "display", "Blood pressure panel"))),
                                "subject", obj("reference", "Patient/" + pat.id()),
                                "component", List.of(
                                        obj("code", obj("coding", List.of(obj("system", "http://loinc.org", "code", "8480-6", "display", "Systolic blood pressure"))),
                                                "valueQuantity", obj("value", jsNumber(vit.systolicBp()), "unit", "mmHg", "system", "http://unitsofmeasure.org", "code", "mm[Hg]")),
                                        obj("code", obj("coding", List.of(obj("system", "http://loinc.org", "code", "8462-4", "display", "Diastolic blood pressure"))),
                                                "valueQuantity", obj("value", jsNumber(vit.diastolicBp()), "unit", "mmHg", "system", "http://unitsofmeasure.org", "code", "mm[Hg]")))),
                        "request", obj("method", "POST", "url", "Observation")));
            }

            List<Encounter.PrescribedItem> rxs = enc.prescriptions() == null ? List.of() : enc.prescriptions();
            for (int idx = 0; idx < rxs.size(); idx++) {
                Encounter.PrescribedItem rx = rxs.get(idx);
                entry.add(obj("fullUrl", "urn:uuid:medrx-" + enc.id() + "-" + idx,
                        "resource", obj("resourceType", "MedicationRequest", "id", "medrx-" + enc.id() + "-" + idx, "status", "active", "intent", "order",
                                "medicationCodeableConcept", obj("text", rx.medicationName()),
                                "subject", obj("reference", "Patient/" + pat.id()),
                                "dosageInstruction", List.of(obj("text", rx.dosage() + " - " + rx.frequency() + " for " + rx.durationDays() + " days. " + rx.instructions())),
                                "dispenseRequest", obj("quantity", obj("value", rx.quantityDispensed(), "unit", "units"))),
                        "request", obj("method", "POST", "url", "MedicationRequest")));
            }
        }
        return bundle;
    }

    /** The TypeScript keyword mapping, verbatim (CLINICAL-RISK: keyword coding, see the class comment). */
    static String icd10(String dx) {
        String d = dx.toLowerCase(Locale.ROOT);
        if (d.contains("palud") || d.contains("malaria")) return "B54";
        if (d.contains("hyper")) return "I10";
        if (d.contains("diab")) return "E11";
        return "R69";
    }

    private static boolean truthy(String s) { return s != null && !s.isEmpty(); }

    private static boolean truthy(Double d) { return d != null && d != 0 && !d.isNaN(); }

    /** A JavaScript number serialises without ".0" when integral. */
    private static Object jsNumber(Double d) { return d == Math.rint(d) && Math.abs(d) < 1e15 ? (Object) d.longValue() : d; }

    private static Map<String, Object> obj(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }
}
