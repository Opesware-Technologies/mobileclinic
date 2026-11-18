package com.opeshealth.research_ctms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.research_ctms.domain.FhirDispenseIngest;
import com.opeshealth.research_ctms.domain.KAnonymity;
import com.opeshealth.research_ctms.domain.PharmacyExports;
import com.opeshealth.research_ctms.domain.PharmacyExports.Source;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Java-only behaviour (D1650-D1655): nothing is invented, categories are real counts, k is enforced. Synthetic data only. */
class FhirIngestStrictnessTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static Object json(String s) { return JSON.readValue(s, Object.class); }

    @Test
    void aDispenseWithoutRequiredFieldsIsAnErrorNotAnInventedDefault() {
        // the TypeScript would ingest this as 10 units of N02BE01 'Essential Medicine' for 'fhir-pt-<clock>'
        var r = FhirDispenseIngest.parse(json("{\"resourceType\":\"Bundle\",\"entry\":[{\"resource\":{\"resourceType\":\"MedicationDispense\"}}]}"), "fac-1", null);
        assertThat(r.records()).isEmpty();
        assertThat(r.errors()).hasSize(4).allMatch(e -> e.startsWith("MedicationDispense[0]: "));
    }

    @Test
    void aMissingBirthDateStaysMissing() {
        var r = FhirDispenseIngest.parse(json("{\"resourceType\":\"Bundle\",\"entry\":[{\"resource\":{\"resourceType\":\"Patient\",\"id\":\"p1\"}},{\"resource\":{\"resourceType\":\"MedicationDispense\",\"id\":\"d1\",\"subject\":{\"reference\":\"Patient/p1\"},"
                + "\"medicationCodeableConcept\":{\"coding\":[{\"code\":\"P01BF01\",\"display\":\"X\"}]},\"quantity\":{\"value\":2}}}]}"), "fac-1", "Centre");
        assertThat(r.errors()).isEmpty();
        assertThat(r.records().get(0).dateOfBirth()).isNull();
        assertThat(PharmacyExports.ageBand(null, LocalDate.of(2026, 11, 12))).isEqualTo("UNKNOWN");
        assertThat(PharmacyExports.ageBand("not-a-date", LocalDate.of(2026, 11, 12))).isEqualTo("UNKNOWN");
    }

    // ---- FHIR R4 strict validation (owner decision 2026-11-16, D1658) ------------------------------------------------------------------------------------------------------------------------------
    private static String bundle(String patient, String dispense) {
        return "{\"resourceType\":\"Bundle\",\"entry\":[{\"resource\":{\"resourceType\":\"Patient\"," + patient + "}},{\"resource\":{\"resourceType\":\"MedicationDispense\"," + dispense + "}}]}";
    }

    private static final String SUBJECT = "\"subject\":{\"reference\":\"Patient/p1\"}";
    private static final String MED = "\"medicationCodeableConcept\":{\"coding\":[{\"code\":\"P01BF01\",\"display\":\"X\"}]}";

    private static FhirDispenseIngest.Parsed dispense(String quantity, String extra) {
        return FhirDispenseIngest.parse(json(bundle("\"id\":\"p1\"", SUBJECT + "," + MED + ",\"quantity\":{\"value\":" + quantity + "}" + extra)), "fac-1", "Centre");
    }

    @Test
    void onlyAJsonObjectBundleIsAccepted() {
        for (String payload : new String[] {"[]", "[{\"resourceType\":\"Bundle\"}]", "\"Bundle\"", "7", "true", "null"})
            assertThat(FhirDispenseIngest.parse(json(payload), "fac-1", null).errors()).as(payload).containsExactly("Payload must be a valid JSON FHIR R4 Bundle object.");
        assertThat(FhirDispenseIngest.parse(json("{\"resourceType\":0,\"entry\":[{}]}"), "fac-1", null).errors()).containsExactly("Expected resourceType 'Bundle', got 'a non-string value'.");
    }

    @Test
    void stringElementsMustBeJsonStringsAndAreNeverCoerced() {
        // a number or boolean where FHIR has a string type: refused, not turned into "7" / "true"
        assertThat(FhirDispenseIngest.parse(json(bundle("\"id\":7", SUBJECT + "," + MED + ",\"quantity\":{\"value\":1}")), "fac-1", null).errors())
                .containsExactly("entry[0].resource.id must be a JSON string.", "MedicationDispense[0]: subject must resolve to a Patient with an id.");
        assertThat(FhirDispenseIngest.parse(json(bundle("\"id\":\"p1\"", "\"id\":12," + SUBJECT + "," + MED + ",\"quantity\":{\"value\":1}")), "fac-1", null).errors()).containsExactly("MedicationDispense[0].id must be a JSON string.");
        assertThat(FhirDispenseIngest.parse(json(bundle("\"id\":\"p1\"", "\"subject\":{\"reference\":true}," + MED + ",\"quantity\":{\"value\":1}")), "fac-1", null).errors()).containsExactly("MedicationDispense[0].subject.reference must be a JSON string.");
        assertThat(FhirDispenseIngest.parse(json(bundle("\"id\":\"p1\"", SUBJECT + ",\"medicationCodeableConcept\":{\"text\":5,\"coding\":[{\"code\":1}]},\"quantity\":{\"value\":1}")), "fac-1", null).errors())
                .containsExactly("MedicationDispense[0].medicationCodeableConcept.coding[0].code must be a JSON string.", "MedicationDispense[0].medicationCodeableConcept.text must be a JSON string.");
        assertThat(FhirDispenseIngest.parse(json(bundle("\"id\":\"p1\",\"gender\":\"F\",\"birthDate\":\"14/05/1990\"", SUBJECT + "," + MED + ",\"quantity\":{\"value\":1}")), "fac-1", null).errors())
                .containsExactly("Patient/p1.birthDate must be a FHIR date (YYYY, YYYY-MM or YYYY-MM-DD).", "Patient/p1.gender must be one of male, female, other, unknown.");
        assertThat(FhirDispenseIngest.parse(json(bundle("\"id\":\"p 1\"", SUBJECT + "," + MED + ",\"quantity\":{\"value\":1}")), "fac-1", null).errors()).first().asString().startsWith("entry[0].resource.id must be a FHIR id");
    }

    @Test
    void aDispenseMustNameItsOwnPatientAndConditionsAreLinkedOnlyBySubject() {
        // no subject: the TypeScript took the first Patient of the bundle
        var noSubject = FhirDispenseIngest.parse(json(bundle("\"id\":\"p1\"", MED + ",\"quantity\":{\"value\":1}")), "fac-1", null);
        assertThat(noSubject.records()).isEmpty();
        assertThat(noSubject.errors()).containsExactly("MedicationDispense[0]: subject must resolve to a Patient with an id.");
        // a Condition of another subject is not this dispense's indication; with none the indication is absent, never ICD-10 R69
        String other = "{\"resourceType\":\"Bundle\",\"entry\":[{\"resource\":{\"resourceType\":\"Patient\",\"id\":\"p1\"}},{\"resource\":{\"resourceType\":\"Condition\",\"subject\":{\"reference\":\"Patient/p2\"},\"code\":{\"coding\":[{\"code\":\"J18.9\"}]}}},"
                + "{\"resource\":{\"resourceType\":\"MedicationDispense\"," + SUBJECT + "," + MED + ",\"quantity\":{\"value\":1}}}]}";
        var r = FhirDispenseIngest.parse(json(other), "fac-1", null);
        assertThat(r.errors()).isEmpty();
        assertThat(r.records().get(0).indicationIcd10()).isNull();
        assertThat(r.records().get(0).indicationDescription()).isNull();
    }

    @Test
    void quantityIsAFinitePositiveDecimalThatTheColumnHoldsExactly() {
        for (String q : new String[] {"0", "-1", "\"12\"", "\"NaN\"", "\"Infinity\"", "true", "1000000000", "1e12", "0.0005", "1.2345"}) {
            var r = dispense(q, "");
            assertThat(r.records()).as(q).isEmpty();
            assertThat(r.errors()).as(q).hasSize(1).allMatch(e -> e.startsWith("MedicationDispense[0]") && e.contains("quantity.value"));
        }
        assertThat(dispense("null", "").errors()).containsExactly("MedicationDispense[0]: quantity.value must be a positive number.");
        assertThat(dispense("999999999.999", "").records().get(0).quantity()).isEqualTo(999999999.999);
        assertThat(dispense("0.001", "").records().get(0).quantity()).isEqualTo(0.001);
        assertThat(dispense("2.50", "").records().get(0).quantity()).isEqualTo(2.5);
        // a non-finite number that did not come from JSON text
        assertThat(FhirDispenseIngest.parse(Map.of("resourceType", "Bundle", "entry", List.of(Map.of("resource", Map.of("resourceType", "Patient", "id", "p1")), Map.of("resource", Map.of("resourceType", "MedicationDispense",
                "subject", Map.of("reference", "Patient/p1"), "medicationCodeableConcept", Map.of("text", "X", "coding", List.of(Map.of("code", "P01BF01"))), "quantity", Map.of("value", Double.NaN))))), "fac-1", null).errors())
                .containsExactly("MedicationDispense[0].quantity.value must be a JSON number.");
    }

    @Test
    void daysSupplyIsAWholeNumberNeitherTruncatedNorRounded() {
        assertThat(dispense("1", "").records().get(0).daysSupply()).isNull();
        assertThat(dispense("1", ",\"daysSupply\":{\"value\":0}").records().get(0).daysSupply()).isZero();
        assertThat(dispense("1", ",\"daysSupply\":{\"value\":3.0}").records().get(0).daysSupply()).isEqualTo(3);
        for (String d : new String[] {"2.6", "2.4", "-1", "\"3\"", "36501"}) {
            var r = dispense("1", ",\"daysSupply\":{\"value\":" + d + "}");
            assertThat(r.records()).as(d).isEmpty();
            assertThat(r.errors()).as(d).hasSize(1).allMatch(e -> e.contains("daysSupply.value"));
        }
    }

    @Test
    void everyStoredValueIsBoundedBeforeInsert() {
        String long301 = "x".repeat(301);
        assertThat(FhirDispenseIngest.parse(json(bundle("\"id\":\"" + "p".repeat(65) + "\"", SUBJECT + "," + MED + ",\"quantity\":{\"value\":1}")), "fac-1", null).errors()).first().asString().isEqualTo("entry[0].resource.id must be at most 64 characters.");
        assertThat(FhirDispenseIngest.parse(json(bundle("\"id\":\"p1\",\"address\":[{\"state\":\"" + "s".repeat(81) + "\"}]", SUBJECT + "," + MED + ",\"quantity\":{\"value\":1}")), "fac-1", null).errors()).containsExactly("Patient/p1.address[0].state must be at most 80 characters.");
        assertThat(FhirDispenseIngest.parse(json(bundle("\"id\":\"p1\"", SUBJECT + ",\"medicationCodeableConcept\":{\"text\":\"" + long301 + "\",\"coding\":[{\"code\":\"" + "A".repeat(21) + "\",\"display\":\"" + long301 + "\"}]},\"quantity\":{\"value\":1,\"unit\":\"" + "u".repeat(41) + "\"}"
                + ",\"dosageInstruction\":[{\"text\":\"" + long301 + "\"}],\"identifier\":[{\"value\":\"" + "i".repeat(201) + "\"}]")), "fac-1", null).errors()).containsExactly(
                "MedicationDispense[0].medicationCodeableConcept.coding[0].code must be at most 20 characters.", "MedicationDispense[0].medicationCodeableConcept.text must be at most 300 characters.",
                "MedicationDispense[0].medicationCodeableConcept.coding[0].display must be at most 300 characters.", "MedicationDispense[0].quantity.unit must be at most 40 characters.",
                "MedicationDispense[0].dosageInstruction[0].text must be at most 300 characters.", "MedicationDispense[0].identifier[0].value must be at most 200 characters.");
        // a bundle of many bad entries gives a bounded report
        StringBuilder many = new StringBuilder("{\"resourceType\":\"Bundle\",\"entry\":[");
        for (int i = 0; i < 60; i++) many.append(i == 0 ? "" : ",").append("{\"resource\":{\"resourceType\":\"MedicationDispense\"}}");
        assertThat(FhirDispenseIngest.parse(json(many + "]}"), "fac-1", null).errors()).hasSize(101).last().asString().isEqualTo("140 further error(s) not listed.");
    }

    @Test
    void anUnknownAtcGroupAndAnUnknownGenderAreSaidToBeUnknown() {
        assertThat(FhirDispenseIngest.drugCategory("M01AE01")).isEqualTo("unclassified");
        assertThat(FhirDispenseIngest.drugCategory("N02BE01")).isEqualTo("analgesic");
        assertThat(FhirDispenseIngest.drugCategory("P01BF01")).isEqualTo("antimalarial");
        assertThat(dispense("1", "").records().get(0).gender()).isEqualTo("unknown");
        for (String g : new String[] {"male", "female", "other", "unknown"})
            assertThat(FhirDispenseIngest.parse(json(bundle("\"id\":\"p1\",\"gender\":\"" + g + "\"", SUBJECT + "," + MED + ",\"quantity\":{\"value\":1}")), "fac-1", null).records().get(0).gender()).isEqualTo(g);
    }

    @Test
    void facilityIsRequired() {
        assertThatThrownBy(() -> FhirDispenseIngest.parse(Map.of(), " ")).isInstanceOf(IllegalArgumentException.class);
    }

    private static List<Source> sources(int patients, String region, String icd) {
        List<Source> out = new ArrayList<>();
        for (int i = 0; i < patients; i++) out.add(new Source("d" + region + i, "f1", region, "pt-" + region + i, "1990-01-01", "female", "Med", "Gen", "P01BF01", "antimalarial", null, 1, "tablets", 3, icd, "x", Instant.parse("2026-11-10T10:00:00Z")));
        return out;
    }

    @Test
    void epidemiologyCountsRealDispensationsAndRemovesSmallCells() {
        List<Source> all = new ArrayList<>(sources(5, "Centre", "B50.9"));
        all.addAll(sources(4, "Littoral", "B50.9"));       // 4 distinct patients: below k
        all.addAll(sources(6, "West", "Z99"));            // not in a syndrome cluster
        var epi = PharmacyExports.epidemiology(all, 5);
        assertThat(epi.rows()).hasSize(1);
        assertThat(epi.rows().get(0)).containsEntry("syndromeCluster", "Acute Febrile / Malaria").containsEntry("reportingRegion", "Centre").containsEntry("distinctPatientCount", 5).containsEntry("dispensationCount", 5);
        assertThat(epi.suppressedCells()).isEqualTo(1);
        assertThat(epi.unclassifiedDispensations()).isEqualTo(6);
        assertThat(epi.rows().get(0).keySet()).doesNotContain("alertLevel", "attackRatePerThousand");   // invented in the TypeScript
    }

    @Test
    void drugBettermentRecordsGoThroughKAnonymityAndInventNothing() {
        List<Map<String, Object>> recs = new ArrayList<>();
        for (Source s : sources(6, "Centre", "B50.9")) recs.add(PharmacyExports.drugBettermentRecord(PharmacyExports.deidentify(s, "SALT-FOR-TEST", LocalDate.of(2026, 11, 12))));
        for (Source s : sources(1, "Adamaoua", "I10")) recs.add(PharmacyExports.drugBettermentRecord(PharmacyExports.deidentify(s, "SALT-FOR-TEST", LocalDate.of(2026, 11, 12))));
        var k = KAnonymity.enforce(recs, 5);
        assertThat(k.report().kAnonymitySatisfied()).isTrue();
        assertThat(k.records()).hasSize(6);                 // the lone Adamaoua record cannot be protected and is removed
        assertThat(k.report().recordsRemoved()).isEqualTo(1);
        assertThat(recs.get(0).toString()).doesNotContain("Efficacy").doesNotContain("reformulation");
        assertThat(recs.get(0)).doesNotContainKeys("patientRef", "pseudonymPatientToken");
    }

    @Test
    void privacyAuditCountsFromRealDataAndNeverAttestsZeroPhi() {
        var a = PharmacyExports.audit("drug_betterment_pharmacology", new PharmacyExports.Counts(3, 0, 7, 0));
        assertThat(a.recordsAuditedCount()).isEqualTo(10);
        assertThat(a.piiFieldsRemoved()).isNotEmpty();
        assertThat(a.piiFieldsRemoved().toString()).doesNotContain("Mbarga").doesNotContain("Mballa").doesNotContain("Ekwalla");
        assertThatThrownBy(() -> PharmacyExports.audit("nope", new PharmacyExports.Counts(0, 0, 0, 0))).isInstanceOf(IllegalArgumentException.class);
    }
}
