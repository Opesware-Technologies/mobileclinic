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
        var r = FhirDispenseIngest.parse(json("{\"resourceType\":\"Bundle\",\"entry\":[{\"resource\":{\"resourceType\":\"Patient\",\"id\":\"p1\"}},{\"resource\":{\"resourceType\":\"MedicationDispense\",\"id\":\"d1\","
                + "\"medicationCodeableConcept\":{\"coding\":[{\"code\":\"P01BF01\",\"display\":\"X\"}]},\"quantity\":{\"value\":2}}}]}"), "fac-1", "Centre");
        assertThat(r.errors()).isEmpty();
        assertThat(r.records().get(0).dateOfBirth()).isNull();
        assertThat(PharmacyExports.ageBand(null, LocalDate.of(2026, 11, 12))).isEqualTo("UNKNOWN");
        assertThat(PharmacyExports.ageBand("not-a-date", LocalDate.of(2026, 11, 12))).isEqualTo("UNKNOWN");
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
