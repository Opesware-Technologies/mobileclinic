package com.opeshealth.research_ctms;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.research_ctms.domain.PharmacyIngest;
import com.opeshealth.research_ctms.domain.PharmacyIngest.Record;
import com.opeshealth.research_ctms.domain.ScrubbingLogExport;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.*;
import com.opeshealth.research_ctms.domain.StudySalts;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Replays vectors produced by the REAL TypeScript (src/db/__tests__/module81Golden.test.ts) against the Java port. */
class Module81GoldenTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static JsonNode doc() throws Exception { return JSON.readTree(java.nio.file.Files.readString(java.nio.file.Path.of("src/test/resources/golden/module81-vectors.json"))); }

    private static String t(JsonNode n, String f) { return n.has(f) ? n.get(f).asString() : null; }

    @Test
    void ingestMatchesTypeScript() throws Exception {
        var ingest = doc().get("ingest");
        for (String key : ingest.propertyNames()) {
            JsonNode c = ingest.get(key);
            var parsed = PharmacyIngest.parse(c.get("input"), null, null, () -> "gen-pt");
            List<String> errs = new ArrayList<>();
            c.get("errors").forEach(e -> errs.add(e.asString()));
            assertThat(parsed.errors()).as(key).isEqualTo(errs);
            assertThat(parsed.records()).as(key).hasSize(c.get("records").size());
            for (int i = 0; i < parsed.records().size(); i++) {
                Record r = parsed.records().get(i);
                JsonNode x = c.get("records").get(i);
                assertThat(r.facilityId()).isEqualTo(t(x, "facilityId"));
                assertThat(r.facilityRegion()).isEqualTo(t(x, "facilityRegion"));
                assertThat(r.patientName()).isEqualTo(t(x, "patientName"));
                assertThat(r.dateOfBirth()).isEqualTo(t(x, "dateOfBirth"));
                assertThat(r.gender()).isEqualTo(t(x, "gender"));
                assertThat(r.phone()).isEqualTo(t(x, "phone"));
                assertThat(r.nationalHealthId()).isEqualTo(t(x, "nationalHealthId"));
                assertThat(r.clinicNumber()).isEqualTo(t(x, "clinicNumber"));
                assertThat(r.village()).isEqualTo(t(x, "village"));
                assertThat(r.healthDistrict()).isEqualTo(t(x, "healthDistrict"));
                assertThat(r.medicationName()).isEqualTo(t(x, "medicationName"));
                assertThat(r.genericName()).isEqualTo(t(x, "genericName"));
                assertThat(r.atcCode()).isEqualTo(t(x, "atcCode"));
                assertThat(r.drugCategory()).isEqualTo(t(x, "drugCategory"));
                assertThat(r.dosage()).isEqualTo(t(x, "dosage"));
                assertThat(r.durationDays()).isEqualTo(x.get("durationDays").asInt());
                assertThat(r.quantityDispensed()).isEqualTo(x.get("quantityDispensed").asDouble());
                assertThat(r.unit()).isEqualTo(t(x, "unit"));
                assertThat(r.indicationIcd10()).isEqualTo(t(x, "indicationIcd10"));
                assertThat(r.indicationDescription()).isEqualTo(t(x, "indicationDescription"));
                assertThat(r.fhirExternalKey()).isEqualTo(t(x, "fhirExternalKey"));
                assertThat(r.patientId()).isEqualTo(x.get("patientIdGiven").isNull() ? "gen-pt" : x.get("patientIdGiven").asString());
                assertThat(r.unitCost()).as("no invented price").isNull();
                assertThat(r.totalCost()).isNull();
            }
        }
    }

    @Test
    void configuredPriceIsUsedNeverInvented() throws Exception {
        var parsed = PharmacyIngest.parse(doc().get("ingest").get("happy").get("input"), null, new BigDecimal("7"), () -> "x");
        assertThat(parsed.records().get(0).totalCost()).isEqualByComparingTo("84");
    }

    @Test
    void duplicatesAreSkippedIdempotentlyAndFailuresDeadLetter() throws Exception {
        var parsed = PharmacyIngest.parse(doc().get("ingest").get("happy").get("input"), null, null, () -> "x");
        var first = PharmacyIngest.ingest(parsed, new HashSet<>());
        assertThat(first.ingestedCount()).isEqualTo(6);
        assertThat(first.skippedDuplicatesCount()).isEqualTo(1); // d1 repeated inside the bundle
        var replay = PharmacyIngest.ingest(parsed, new HashSet<>(first.accepted().stream().map(Record::fhirExternalKey).toList()));
        assertThat(replay.ingestedCount()).isZero();
        assertThat(replay.skippedDuplicatesCount()).isEqualTo(7);
        var bad = PharmacyIngest.ingest(PharmacyIngest.parse(doc().get("ingest").get("notBundle").get("input"), null, null, () -> "x"), new HashSet<>());
        assertThat(bad.deadLettered()).isTrue();
        assertThat(bad.ingestedCount()).isZero();
    }

    @Test
    void saltInitialAndRotationMatchTypeScript() throws Exception {
        for (JsonNode s : doc().get("salts")) {
            var init = StudySalts.initial(s.get("protocolId").asString(), s.get("masterKey").asString());
            assertThat(init.salt()).isEqualTo(s.get("initialSalt").asString());
            var rot = StudySalts.rotate(init, s.get("entropyHex").asString());
            assertThat(rot.salt()).isEqualTo(s.get("rotatedSalt").asString());
            assertThat(rot.keyVersion()).isEqualTo(s.get("rotatedVersion").asInt());
            assertThat(StudySalts.rotate(rot, s.get("entropyHex").asString()).salt()).isNotEqualTo(rot.salt()); // rotation unlinks
        }
        assertThat(StudySalts.initial("  ", "k").protocolId()).isEqualTo(StudySalts.DEFAULT_PROTOCOL);
    }

    private static List<Entry> logs() throws Exception {
        List<Entry> out = new ArrayList<>();
        for (JsonNode l : doc().get("scrubbing").get("logs")) {
            List<String> rules = new ArrayList<>();
            l.get("rulesApplied").forEach(r -> rules.add(r.asString()));
            out.add(new Entry(l.get("logId").asString(), Instant.parse(l.get("timestamp").asString()), Operation.valueOf(l.get("operationType").asString()), Category.fromDb(l.get("selectedCategory").asString()), l.get("categoryLabel").asString(),
                    Format.fromDb(l.get("outputFormat").asString()), l.get("recordCount").asLong(), l.get("piiFieldsScrubbedCount").asLong(), l.get("complianceStandard").asString(), rules, Validation.valueOf(l.get("schemaValidationStatus").asString()),
                    l.get("certificateDigestShort").asString(), l.get("zeroPhiAttested").asBoolean(), "t"));
        }
        return out;
    }

    @Test
    void scrubbingCsvAndJsonMatchTypeScript() throws Exception {
        assertThat(ScrubbingLogExport.csv(logs())).isEqualTo(doc().get("scrubbing").get("csv").asString());
        JsonNode expected = doc().get("scrubbing").get("json");
        JsonNode actual = JSON.readTree(ScrubbingLogExport.json(logs(), Instant.parse("2026-11-15T00:00:00Z")));
        assertThat(actual.get("exportedAt").asString()).isEqualTo("2026-11-15T00:00:00.000Z");
        assertThat(actual.get("containsPhiOrPii").asBoolean()).isFalse();
        assertThat(actual.get("totalEntries")).isEqualTo(expected.get("totalEntries"));
        assertThat(actual.get("entries")).isEqualTo(expected.get("entries"));
    }

    @Test
    void csvNeutralisesFormulaInjection() throws Exception {
        var l = logs().get(0);
        var evil = new Entry(l.logId(), l.occurredAt(), l.operation(), l.category(), "=HYPERLINK(\"x\")", l.format(), 1, 1, "@cmd", List.of("+x"), l.validation(), "d", false, "t");
        String csv = ScrubbingLogExport.csv(List.of(evil));
        assertThat(csv).contains("\"'=HYPERLINK(\"\"x\"\")\"").contains("'@cmd").contains("'+x");
    }
}
