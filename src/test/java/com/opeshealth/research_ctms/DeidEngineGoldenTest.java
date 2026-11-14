package com.opeshealth.research_ctms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.research_ctms.domain.DeidEngine;
import com.opeshealth.research_ctms.domain.DeidEngine.SourcePatient;
import com.opeshealth.research_ctms.domain.DeidPipelines.*;
import com.opeshealth.research_ctms.domain.ExportJobs;
import com.opeshealth.research_ctms.domain.KAnonymity;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Golden-vector parity of the Java de-identification engine with the REAL TypeScript clinicalDeidentifier (vectors from src/db/__tests__/deidExportGolden.test.ts), plus mutation checks proving the replay can fail,
 * plus the rules the Java adds (k-anonymity truthfulness, residual identifier scan, state machine).
 */
class DeidEngineGoldenTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static JsonNode doc;

    private static JsonNode doc() throws Exception {
        if (doc == null) doc = JSON.readTree(java.nio.file.Files.readString(java.nio.file.Path.of("src/test/resources/golden/deid-export-vectors.json")));
        return doc;
    }

    private static Pipeline pipeline(JsonNode c) {
        JsonNode s = c.get("standardRules");
        var std = new StandardRules(s.get("scrubNames").asBoolean(), s.get("scrubPhones").asBoolean(), s.get("scrubEmails").asBoolean(), s.get("scrubDates").asBoolean(), s.get("scrubNationalIds").asBoolean(), s.get("scrubLocations").asBoolean(),
                s.get("clampOver89").asBoolean());
        List<CustomRule> rules = new ArrayList<>();
        c.get("customRules").forEach(r -> rules.add(new CustomRule(r.get("id").asString(), r.get("name").asString(), r.get("description").asString(), RuleType.fromDb(r.get("ruleType").asString()), r.get("pattern").asString(),
                r.get("replacement").asString(), Scope.fromDb(r.get("scope").asString()), r.get("caseSensitive").asBoolean(), r.get("enabled").asBoolean())));
        return new Pipeline(c.get("id").asString(), c.get("name").asString(), "", Origin.fromDb(c.get("presetOrigin").asString()), c.get("pseudonymSalt").asString(), c.get("pseudonymPrefix").asString(), Age.fromDb(c.get("ageStrategy").asString()),
                Temporal.fromDb(c.get("temporalStrategy").asString()), Geo.fromDb(c.get("geoStrategy").asString()), std, rules, "t", Instant.EPOCH, Instant.EPOCH, null, 1);
    }

    private static Map<String, Pipeline> pipelines() throws Exception {
        Map<String, Pipeline> m = new LinkedHashMap<>();
        doc().get("configs").forEach(c -> m.put(c.get("id").asString(), pipeline(c)));
        return m;
    }

    private static List<SourcePatient> patients() throws Exception {
        List<SourcePatient> out = new ArrayList<>();
        doc().get("patients").forEach(p -> {
            List<String> allergies = new ArrayList<>(), chronic = new ArrayList<>();
            p.get("knownAllergies").forEach(x -> allergies.add(x.asString()));
            p.get("chronicConditions").forEach(x -> chronic.add(x.asString()));
            out.add(new SourcePatient(p.get("id").asString(), "f1", p.get("clinicNumber").asString(), p.has("nationalHealthId") ? p.get("nationalHealthId").asString() : null, p.get("fullName").asString(), p.get("age").asInt(),
                    p.get("gender").asString(), p.get("phone").asString(), p.get("village").asString(), p.has("region") ? p.get("region").asString() : null, p.has("healthDistrict") ? p.get("healthDistrict").asString() : null,
                    p.get("emergencyContact").asString(), allergies, chronic, Instant.parse(p.get("registeredAt").asString())));
        });
        return out;
    }

    // ---- replays: each returns the vectors where Java and the TypeScript disagree --------------------------------------------------
    private static List<String> tokenMismatches() throws Exception {
        List<String> bad = new ArrayList<>();
        for (JsonNode t : doc().get("tokens")) {
            if (!DeidEngine.token(t.get("prefix").asString(), t.get("id").asString(), t.get("salt").asString()).equals(t.get("token").asString())) bad.add("token " + t.get("prefix").asString() + "/" + t.get("id").asString());
        }
        return bad;
    }

    private static List<String> ageMismatches(boolean mutateBoundary) throws Exception {
        List<String> bad = new ArrayList<>();
        for (JsonNode a : doc().get("ages")) {
            int age = a.get("age").asInt();
            String got = DeidEngine.ageBand(mutateBoundary && age == 90 ? 89 : age, Age.fromDb(a.get("strategy").asString()), a.get("clamp").asBoolean());
            if (!got.equals(a.get("band").asString())) bad.add(a.get("strategy").asString() + "/" + a.get("clamp").asBoolean() + "/" + age + ": " + got + " vs " + a.get("band").asString());
        }
        return bad;
    }

    private static Map<String, Long> counts(JsonNode n) {
        Map<String, Long> m = new java.util.TreeMap<>();
        n.properties().forEach(e -> m.put(e.getKey(), e.getValue().asLong()));
        return m;
    }

    private static List<String> scrubMismatches() throws Exception {
        Map<String, Pipeline> cfgs = pipelines();
        List<String> bad = new ArrayList<>();
        int i = 0;
        for (JsonNode v : doc().get("scrubs")) {
            i++;
            Pipeline p = cfgs.get(v.get("config").asString());
            String hint = v.get("hint").isNull() ? null : v.get("hint").asString();
            var std = DeidEngine.scrubStandard(v.get("text").asString(), p.standardRules(), hint);
            var custom = DeidEngine.applyCustomStringRules(std.text(), p.customRules(), Scope.FREE_TEXT);
            if (!custom.text().equals(v.get("scrubbedText").asString())) bad.add("scrub#" + i + " text: " + custom.text() + " vs " + v.get("scrubbedText").asString());
            if (!counts(v.get("standardMatches")).equals(std.standardMatches())) bad.add("scrub#" + i + " standard counts " + std.standardMatches() + " vs " + v.get("standardMatches"));
            if (!counts(v.get("customMatches")).equals(custom.hitsByRule())) bad.add("scrub#" + i + " custom counts " + custom.hitsByRule() + " vs " + v.get("customMatches"));
        }
        return bad;
    }

    private static List<String> cohortMismatches(String saltOverride) throws Exception {
        Map<String, Pipeline> cfgs = pipelines();
        List<SourcePatient> ps = patients();
        List<String> bad = new ArrayList<>();
        for (JsonNode v : doc().get("cohorts")) {
            Pipeline p = cfgs.get(v.get("config").asString());
            if (saltOverride != null) p = new Pipeline(p.id(), p.name(), p.description(), p.origin(), saltOverride, p.pseudonymPrefix(), p.age(), p.temporal(), p.geo(), p.standardRules(), p.customRules(), "t", Instant.EPOCH, Instant.EPOCH, null, 1);
            var c = DeidEngine.cohort(ps, p);
            String id = v.get("config").asString();
            if (!JSON.valueToTree(c.records()).equals(v.get("records"))) bad.add(id + " records");
            if (c.totalStandard() != v.get("totalStandardPiiScrubbed").asLong()) bad.add(id + " std total " + c.totalStandard() + " vs " + v.get("totalStandardPiiScrubbed"));
            if (c.totalCustom() != v.get("totalCustomMatchesScrubbed").asLong()) bad.add(id + " custom total " + c.totalCustom() + " vs " + v.get("totalCustomMatchesScrubbed"));
            if (c.fieldsSuppressedOrHashed() != v.get("totalFieldsSuppressedOrHashed").asLong()) bad.add(id + " suppressed/hashed");
            Map<String, Long> hits = new LinkedHashMap<>(c.standardHits());
            hits.putAll(c.customHits());
            for (JsonNode h : v.get("ruleHits")) {
                Long got = hits.get(h.get("ruleId").asString());
                if (got == null || got != h.get("matchCount").asLong()) bad.add(id + " rule " + h.get("ruleId").asString() + " " + got + " vs " + h.get("matchCount"));
            }
            if (hits.size() != v.get("ruleHits").size()) bad.add(id + " rule count");
        }
        return bad;
    }

    private static List<String> kanonMismatches() throws Exception {
        List<Map<String, Object>> input = new ArrayList<>();
        doc().get("kanonInput").forEach(r -> input.add(JSON.convertValue(r, new tools.jackson.core.type.TypeReference<LinkedHashMap<String, Object>>() {})));
        List<String> bad = new ArrayList<>();
        for (JsonNode v : doc().get("kanon")) {
            var r = KAnonymity.generalise(input, v.get("k").asInt());
            if (!JSON.valueToTree(r.records()).equals(v.get("records"))) bad.add("k=" + v.get("k") + " records");
            JsonNode rep = v.get("report");
            var m = r.report();
            if (m.totalRecordsEvaluated() != rep.get("totalRecordsEvaluated").asInt() || m.distinctEquivalenceClasses() != rep.get("distinctEquivalenceClasses").asInt() || m.smallCellsDetected() != rep.get("smallCellsDetected").asInt()
                    || m.smallCellsSuppressed() != rep.get("smallCellsSuppressed").asInt()) bad.add("k=" + v.get("k") + " report counts");
            if (!JSON.valueToTree(m.smallCellSamples()).toString().equals(rep.get("smallCellSamples").toString())) bad.add("k=" + v.get("k") + " samples");
        }
        return bad;
    }

    @Test
    void pseudonymTokensMatchTheTypeScript() throws Exception { assertThat(tokenMismatches()).isEmpty(); }

    @Test
    void ageStrategiesMatchTheTypeScriptForEveryAgeAndAreMutationSensitive() throws Exception {
        assertThat(doc().get("ages").size()).isGreaterThan(1000);
        assertThat(ageMismatches(false)).isEmpty();
        assertThat(ageMismatches(true)).isNotEmpty();      // mutation: treating 90 as 89 must be caught
    }

    @Test
    void freeTextScrubbingMatchesTheTypeScript() throws Exception {
        assertThat(doc().get("scrubs").size()).isGreaterThan(200);
        assertThat(scrubMismatches()).isEmpty();
    }

    @Test
    void cohortRecordsCountsAndCustomRulesMatchTheTypeScriptAndTheReplayCanFail() throws Exception {
        assertThat(cohortMismatches(null)).isEmpty();
        assertThat(cohortMismatches("a-different-salt")).isNotEmpty();      // mutation: another salt changes every token
    }

    @Test
    void kAnonymityGeneralisationMatchesTheTypeScript() throws Exception { assertThat(kanonMismatches()).isEmpty(); }

    // ---- what Java adds -------------------------------------------------------------------------------------------------------
    @Test
    void kAnonymityIsTruthfulWhereTheTypeScriptAlwaysSaidSatisfied() throws Exception {
        List<Map<String, Object>> recs = new ArrayList<>();
        for (int i = 0; i < 6; i++) recs.add(new LinkedHashMap<>(Map.of("researchSubjectToken", "A" + i, "ageBand", "30-34", "gender", "female", "region", "Littoral")));
        recs.add(new LinkedHashMap<>(Map.of("researchSubjectToken", "R1", "ageBand", "90+", "gender", "male", "region", "Centre")));   // a rare record: generalised alone it is still a class of one
        var generalised = KAnonymity.generalise(recs, 5);
        assertThat(generalised.report().kAnonymitySatisfied()).isTrue();      // TypeScript: asserted, although the generalised class has one subject
        var enforced = KAnonymity.enforce(recs, 5);
        assertThat(enforced.records()).hasSize(6);
        assertThat(enforced.report().recordsRemoved()).isEqualTo(1);
        assertThat(enforced.report().kAnonymitySatisfied()).isTrue();
        assertThat(enforced.keptIndexes()).containsExactly(0, 1, 2, 3, 4, 5);
        assertThatThrownBy(() -> KAnonymity.enforce(recs, 4)).isInstanceOf(IllegalArgumentException.class);
        // several rare records that generalise into one shared class of at least k are released generalised, not removed
        List<Map<String, Object>> many = new ArrayList<>(recs.subList(0, 6));
        for (int i = 0; i < 5; i++) many.add(new LinkedHashMap<>(Map.of("researchSubjectToken", "S" + i, "ageBand", "40-44", "gender", "male", "region", "Centre" + i)));
        var kept = KAnonymity.enforce(many, 5);
        assertThat(kept.records()).hasSize(11);
        assertThat(kept.records().get(10).get("region")).isEqualTo("NATIONAL_GENERALIZED");
        assertThat(kept.report().recordsRemoved()).isZero();
    }

    @Test
    void theResidualScanFindsIdentifiersAndIgnoresPseudonymTokens() {
        String token = "RSUB-" + "6770123456".repeat(6) + "ABCD";      // 64 hex-like characters containing a digit run that looks like a phone number
        var clean = List.<Map<String, Object>>of(new LinkedHashMap<>(Map.of("researchSubjectToken", token, "ageBand", "30-34", "knownAllergies", List.of("Penicillin"))));
        assertThat(ExportJobs.residualPhiHits(clean, java.util.Set.of("Jean Dupont"))).isZero();
        assertThat(ExportJobs.residualPhiHits(List.of(new LinkedHashMap<>(Map.of("note", "call 677123456"))), java.util.Set.of())).isEqualTo(1);
        assertThat(ExportJobs.residualPhiHits(List.of(new LinkedHashMap<>(Map.of("note", "mail a.b@example.org"))), java.util.Set.of())).isEqualTo(1);
        assertThat(ExportJobs.residualPhiHits(List.of(new LinkedHashMap<>(Map.of("notes", List.of("saw Jean DUPONT today")))), java.util.Set.of("Jean Dupont"))).isEqualTo(1);
        assertThat(ExportJobs.residualPhiHits(List.of(new LinkedHashMap<>(Map.of("note", "on 2026-03-05"))), java.util.Set.of())).isEqualTo(1);
    }

    @Test
    void aSystemUuidWithLongDigitRunsIsNotMistakenForAnIdentifier() {
        // regression: the pipeline id (a random UUID) sat in every record and occasionally matched the phone pattern, failing a job at random
        var recs = List.<Map<String, Object>>of(new LinkedHashMap<>(Map.of("pipelineId", "12345678-1234-1234-1234-000670123456")), new LinkedHashMap<>(Map.of("pipelineId", "12345678-1234-1234-1234-000233456789")));
        assertThat(ExportJobs.residualPhiHits(recs, java.util.Set.of())).isZero();
    }

    @Test
    void aCatastrophicCustomRegexIsStoppedByTheBudget() {
        var rule = new CustomRule("r", "evil", "", RuleType.REGEX, "a*?b", "x", Scope.ALL, true, true);      // quadratic scanning: every start position reads to the end
        assertThatThrownBy(() -> DeidEngine.applyCustomStringRules("a".repeat(4000), List.of(rule), Scope.FREE_TEXT)).isInstanceOf(DeidEngine.RuleBudgetExceededException.class);
    }

    @Test
    void theJobStateMachineOnlyMovesForward() {
        var req = new ExportJobs.Request("p1", "IRB-X", "research", 5, java.util.Set.of("f1"));
        var queued = ExportJobs.Job.queued("j", req, 1, false, "u", Instant.EPOCH);
        assertThat(queued.status()).isEqualTo(ExportJobs.Status.QUEUED);
        assertThatThrownBy(() -> queued.complete(Instant.EPOCH)).isInstanceOf(ExportJobs.ExportJobException.class);
        assertThatThrownBy(() -> queued.fail("X", "m", Instant.EPOCH)).isInstanceOf(ExportJobs.ExportJobException.class);
        var running = queued.start(List.of("f1"), List.of(), Instant.EPOCH.plusSeconds(1));
        assertThat(running.startedAt()).isNotNull();
        assertThatThrownBy(() -> running.start(List.of(), List.of(), Instant.EPOCH)).isInstanceOf(ExportJobs.ExportJobException.class);
        var done = running.complete(Instant.EPOCH.plusSeconds(2));
        assertThat(done.finishedAt()).isNotNull();
        assertThat(done.version()).isEqualTo(3);
        for (var next : ExportJobs.Status.values()) assertThat(done.status().canMoveTo(next)).isFalse();      // terminal
        var failed = running.fail(ExportJobs.Failure.NO_RECORDS, "none", Instant.EPOCH.plusSeconds(2));
        assertThat(failed.errorCode()).isEqualTo("NO_RECORDS");
        for (var next : ExportJobs.Status.values()) assertThat(failed.status().canMoveTo(next)).isFalse();
    }

    @Test
    void requestsHaveNoSilentDefaults() {
        assertThatThrownBy(() -> new ExportJobs.Request("p", " ", "use", 5, java.util.Set.of("f"))).isInstanceOf(ExportJobs.ExportJobException.class);
        assertThatThrownBy(() -> new ExportJobs.Request("p", "IRB", "use", 4, java.util.Set.of("f"))).isInstanceOf(ExportJobs.ExportJobException.class);
        assertThatThrownBy(() -> new ExportJobs.Request("p", "IRB", "use", 5, java.util.Set.of())).isInstanceOf(ExportJobs.ExportJobException.class);
        assertThatThrownBy(() -> new ExportJobs.Request(null, "IRB", "use", 5, java.util.Set.of("f"))).isInstanceOf(ExportJobs.ExportJobException.class);
    }

    @Test
    void anArtefactCannotAttestWhatItCannotProve() {
        String sum = "a".repeat(64);
        assertThatThrownBy(() -> new ExportJobs.Artefact("j", "f.json", "application/json", 3, 3, 0, Map.of("f1", 2L), sum, 10, true, 0, "C", "COMPLIANT_ZERO_PHI", "S", Instant.EPOCH)).isInstanceOf(ExportJobs.ExportJobException.class);   // counts do not add up
        assertThatThrownBy(() -> new ExportJobs.Artefact("j", "f.json", "application/json", 3, 3, 0, Map.of("f1", 3L), sum, 10, true, 2, "C", "COMPLIANT_ZERO_PHI", "S", Instant.EPOCH)).isInstanceOf(ExportJobs.ExportJobException.class);   // PHI found
        assertThatThrownBy(() -> new ExportJobs.Artefact("j", "f.json", "application/json", 3, 3, 0, Map.of("f1", 3L), "xyz", 10, true, 0, "C", "COMPLIANT_ZERO_PHI", "S", Instant.EPOCH)).isInstanceOf(ExportJobs.ExportJobException.class);        // no checksum
        assertThat(new ExportJobs.Artefact("j", "f.json", "application/json", 3, 3, 0, Map.of("f1", 3L), sum, 10, true, 0, "C", "COMPLIANT_ZERO_PHI", "S", Instant.EPOCH).recordCount()).isEqualTo(3);
    }
}
