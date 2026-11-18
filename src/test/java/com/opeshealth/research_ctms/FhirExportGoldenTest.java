package com.opeshealth.research_ctms;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.research_ctms.domain.FhirDispenseIngest;
import com.opeshealth.research_ctms.domain.PharmacyExports;
import com.opeshealth.research_ctms.domain.PharmacyExports.Source;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Replays vectors produced by the REAL TypeScript (src/db/__tests__/fhirExportGolden.test.ts, TZ=UTC): FHIR bundle parsing, pharmacy de-identification, the age band and the WHO ATC hierarchy. */
class FhirExportGoldenTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final LocalDate AS_OF = LocalDate.of(2026, 11, 12);   // the TypeScript hard-codes this reference date

    private static JsonNode doc() throws Exception { return JSON.readTree(java.nio.file.Files.readString(java.nio.file.Path.of("src/test/resources/golden/fhir-export-vectors.json"))); }

    private static String t(JsonNode n, String f) { return n.get(f).isNull() ? null : n.get(f).asString(); }

    /** Java departs from the TypeScript vectors here by owner decision (D1659): an ATC code outside the known groups is "unclassified", not "analgesic"; an absent or FHIR "unknown" gender stays "unknown", not "other". */
    static String javaCategory(String tsCategory, String atc) { return "analgesic".equals(tsCategory) && !atc.startsWith("N02") ? "unclassified" : tsCategory; }

    static String javaGender(String tsGender, JsonNode patient) {
        if (!"other".equals(tsGender)) return tsGender;
        JsonNode g = patient == null ? null : patient.get("gender");
        return g != null && "other".equals(g.asString()) ? "other" : "unknown";
    }

    static JsonNode patientOf(JsonNode bundle, String id) {
        for (JsonNode e : bundle.path("entry")) if ("Patient".equals(e.path("resource").path("resourceType").asString("")) && id.equals(e.path("resource").path("id").asString(""))) return e.get("resource");
        return null;
    }

    @Test
    void parseMatchesTypeScript() throws Exception {
        JsonNode parse = doc().get("parse");
        int cases = 0;
        for (String key : parse.propertyNames()) {
            JsonNode c = parse.get(key);
            Object input = JSON.readValue(c.get("input").toString(), Object.class);
            var r = FhirDispenseIngest.parse(input, "fac-test-1", "Littoral");
            List<String> errs = new ArrayList<>();
            c.get("errors").forEach(e -> errs.add(e.asString()));
            assertThat(r.errors()).as(key).isEqualTo(errs);
            assertThat(r.records()).as(key).hasSize(c.get("records").size());
            for (int i = 0; i < r.records().size(); i++) {
                var d = r.records().get(i);
                JsonNode x = c.get("records").get(i);
                assertThat(d.externalKey()).as(key).isEqualTo(t(x, "fhirExternalKey"));
                assertThat(d.patientRef()).as(key).isEqualTo(t(x, "patientId"));
                assertThat(d.dateOfBirth()).as(key).isEqualTo(t(x, "dateOfBirth"));
                assertThat(d.gender()).as(key).isEqualTo(javaGender(t(x, "gender"), patientOf(c.get("input"), d.patientRef())));
                assertThat(d.region()).as(key).isEqualTo(t(x, "facilityRegion"));
                assertThat(d.medicationName()).as(key).isEqualTo(t(x, "medicationName"));
                assertThat(d.genericName()).as(key).isEqualTo(t(x, "genericName"));
                assertThat(d.atcCode()).as(key).isEqualTo(t(x, "atcCode"));
                assertThat(d.drugCategory()).as(key).isEqualTo(javaCategory(t(x, "drugCategory"), d.atcCode()));
                assertThat(d.dosageText()).as(key).isEqualTo(t(x, "dosage"));
                assertThat(d.daysSupply()).as(key).isEqualTo(x.get("durationDays").asInt());
                assertThat(d.quantity()).as(key).isEqualTo(x.get("quantityDispensed").asDouble());
                assertThat(d.unit()).as(key).isEqualTo(t(x, "unit"));
                assertThat(d.indicationIcd10()).as(key).isEqualTo(t(x, "indicationIcd10"));
                assertThat(d.indicationDescription()).as(key).isEqualTo(t(x, "indicationDescription"));
            }
            cases++;
        }
        assertThat(cases).isGreaterThanOrEqualTo(13);
    }

    @Test
    void deidentificationMatchesTypeScript() throws Exception {
        JsonNode root = doc();
        String salt = root.get("salt").asString();
        int n = 0;
        for (JsonNode v : root.get("deid")) {
            var src = new Source(v.get("id").asString(), "fac-test-1", "Littoral", v.get("patientId").asString(), v.get("dateOfBirth").asString(), v.get("gender").asString(), "Med", "Gen", v.get("atcCode").asString(), "antibiotic", "1 tab", 10, "tablets", 5,
                    "B50.9", "Malaria", Instant.parse(v.get("dispensedAt").asString()));
            var m = PharmacyExports.deidentify(src, salt, AS_OF);
            String id = v.get("id").asString();
            assertThat(m.get("recordToken")).as(id).isEqualTo(v.get("recordToken").asString());
            assertThat(m.get("pseudonymPatientToken")).as(id).isEqualTo(v.get("pseudonymPatientToken").asString());
            assertThat(m.get("ageBand")).as(id).isEqualTo(v.get("ageBand").asString());
            assertThat(m.get("dispensationYear")).as(id).isEqualTo(v.get("dispensationYear").asInt());
            assertThat(m.get("dispensationQuarter")).as(id).isEqualTo(v.get("dispensationQuarter").asString());
            assertThat(m.get("relativeDayOffset")).as(id).isEqualTo(v.get("relativeDayOffset").asInt());
            n++;
        }
        assertThat(n).isGreaterThanOrEqualTo(70);
    }

    @Test
    void ageBandsMatchTypeScript() throws Exception {
        for (JsonNode v : doc().get("ageBands")) assertThat(PharmacyExports.ageBand(v.get("dob").asString(), AS_OF)).as(v.get("dob").asString()).isEqualTo(v.get("band").asString());
    }

    @Test
    void atcHierarchyMatchesTypeScript() throws Exception {
        for (JsonNode v : doc().get("atc")) {
            var h = PharmacyExports.atcHierarchy(v.get("code").asString(), v.get("genericName").asString());
            JsonNode e = v.get("hierarchy");
            for (String level : e.propertyNames()) assertThat(h.get(level)).as(v.get("code").asString() + " " + level).isEqualTo(e.get(level).asString());
            assertThat(h).hasSize(5);
        }
    }
}
