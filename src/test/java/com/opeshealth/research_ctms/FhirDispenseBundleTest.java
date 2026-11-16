package com.opeshealth.research_ctms;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.research_ctms.domain.FhirDispenseBundle;
import com.opeshealth.research_ctms.domain.FhirDispenseBundle.Dialect;
import com.opeshealth.research_ctms.domain.FhirDispenseIngest;
import com.opeshealth.research_ctms.domain.PharmacyIngest;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The one FHIR bundle parser behind both ingest paths (D1656). Synthetic data only. */
class FhirDispenseBundleTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static JsonNode tree(String s) { return JSON.readTree(s); }

    private static String bundle(String patientId, String dispenseExtra, String quantity) {
        return "{\"resourceType\":\"Bundle\",\"entry\":[{\"resource\":{\"resourceType\":\"Patient\",\"id\":" + patientId + ",\"address\":[{\"state\":\"Centre\"}]}},"
                + "{\"resource\":{\"resourceType\":\"MedicationDispense\"," + dispenseExtra + "\"medicationCodeableConcept\":{\"coding\":[{\"code\":\"P01BF01\",\"display\":\"X\"}]},\"quantity\":{\"value\":" + quantity + "},\"daysSupply\":{\"value\":2.6}}}]}";
    }

    @Test
    void bothIngestPathsReadTheSameRowsFromTheSameBundle() {
        JsonNode b = tree(bundle("\"p1\"", "\"id\":\" d1 \",", "3"));
        for (Dialect d : Dialect.values()) {
            var parsed = FhirDispenseBundle.parse(b, d);
            assertThat(parsed.errors()).isEmpty();
            var row = parsed.rows().get(0);
            assertThat(row.patientId()).isEqualTo("p1");
            assertThat(row.atcCode()).isEqualTo("P01BF01");
            assertThat(row.medicationText()).isNull();
            assertThat(row.medicationDisplay()).isEqualTo("X");
            assertThat(row.quantity()).isEqualTo(3.0);
            assertThat(row.addressState()).isEqualTo("Centre");
            assertThat(row.externalId()).isEqualTo("d1");
            assertThat(row.birthDate()).isNull();
        }
        var lenient = PharmacyIngest.parse(b, null, null, () -> "gen").records().get(0);
        var strict = FhirDispenseIngest.parse(b, "fac-1", null).records().get(0);
        assertThat(lenient.atcCode()).isEqualTo(strict.atcCode());
        assertThat(lenient.medicationName()).isEqualTo(strict.medicationName());
        assertThat(lenient.quantityDispensed()).isEqualTo(strict.quantity());
        assertThat(lenient.fhirExternalKey()).isEqualTo("th-hgy-001::d1");
        assertThat(strict.externalKey()).isEqualTo("fac-1::d1");
        // each path keeps its own policy for absent or fractional values
        assertThat(lenient.dateOfBirth()).isEqualTo("1990-01-01");
        assertThat(strict.dateOfBirth()).isNull();
        assertThat(lenient.durationDays()).isEqualTo(2);
        assertThat(strict.daysSupply()).isEqualTo(3);
    }

    @Test
    void aQuantityThatIsNotAFinitePositiveNumberIsRefusedByTheStrictPath() {
        for (String q : new String[] {"\"NaN\"", "\"Infinity\"", "\"abc\"", "0", "-1", "true", "null"}) {
            var r = FhirDispenseIngest.parse(tree(bundle("\"p1\"", "", q)), "fac-1", null);
            assertThat(r.records()).as(q).isEmpty();
            assertThat(r.errors()).as(q).containsExactly("MedicationDispense[0]: quantity.value must be a positive number.");
        }
        assertThat(FhirDispenseIngest.parse(tree(bundle("\"p1\"", "", "\" 2.5 \"")), "fac-1", null).records().get(0).quantity()).isEqualTo(2.5);
    }

    /** Inputs on which the two paths disagreed before they shared a parser and that no golden vector settles: kept as they were (owner decision, D1656). */
    @Test
    void unsettledDisagreementsStayReachableAsTheyWere() {
        // a JSON array as payload
        assertThat(PharmacyIngest.parse(tree("[]"), null, null, () -> "gen").errors()).containsExactly("Payload must be a valid JSON FHIR R4 Bundle object.");
        assertThat(FhirDispenseIngest.parse(tree("[]"), "fac-1", null).errors()).containsExactly("Expected resourceType 'Bundle', got 'undefined'.", "FHIR R4 Bundle must contain a non-empty entry array.");
        // a non-string scalar where a string is expected
        assertThat(PharmacyIngest.parse(tree("{\"resourceType\":0}"), null, null, () -> "gen").errors().get(0)).isEqualTo("Expected resourceType 'Bundle', got '0'.");
        assertThat(FhirDispenseIngest.parse(tree("{\"resourceType\":0}"), "fac-1", null).errors().get(0)).isEqualTo("Expected resourceType 'Bundle', got 'undefined'.");
        JsonNode numericIds = tree(bundle("7.0", "\"id\":12.0,", "1"));
        assertThat(PharmacyIngest.parse(numericIds, null, null, () -> "gen").records().get(0).fhirExternalKey()).isEqualTo("th-hgy-001::12.0");
        assertThat(FhirDispenseIngest.parse(numericIds, "fac-1", null).records().get(0).externalKey()).isEqualTo("fac-1::12");
        assertThat(FhirDispenseIngest.parse(numericIds, "fac-1", null).records().get(0).patientRef()).isEqualTo("7");
        JsonNode zeroId = tree(bundle("0", "", "1"));
        assertThat(PharmacyIngest.parse(zeroId, null, null, () -> "gen").records().get(0).patientId()).isEqualTo("0");
        assertThat(FhirDispenseIngest.parse(zeroId, "fac-1", null).errors()).containsExactly("MedicationDispense[0]: subject must resolve to a Patient with an id.");
    }
}
