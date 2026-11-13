package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.inpatient_acute.domain.News2;
import com.opeshealth.outpatient_clinical.domain.ClinicalDecisionSupport;
import com.opeshealth.outpatient_clinical.domain.TriageScoring;
import com.opeshealth.outpatient_clinical.domain.Vitals;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * PARITY with the TypeScript clinical rules: every golden vector was produced by running the real TypeScript code
 * (src/db/__tests__/clinicalRulesGolden.test.ts). The Java port must reproduce score, acuity, texts, triggers and alert lists exactly.
 */
class ClinicalRulesParityTest {
    private static JsonNode golden;

    @BeforeAll
    static void load() throws Exception {
        try (InputStream in = ClinicalRulesParityTest.class.getResourceAsStream("/golden/clinical-rules-vectors.json")) {
            assertThat(in).as("golden vectors on the classpath").isNotNull();
            golden = JsonMapper.builder().build().readTree(in);
        }
    }

    private static Double num(JsonNode n, String f) { return n.has(f) ? n.get(f).asDouble() : null; }

    private static Vitals vitals(JsonNode v) {
        return new Vitals(num(v, "systolicBp"), num(v, "heartRate"), num(v, "respiratoryRate"), num(v, "temperatureC"), num(v, "spO2Percent"), num(v, "bloodGlucoseMgDl"));
    }

    private static List<String> strings(JsonNode arr) {
        List<String> l = new ArrayList<>();
        arr.forEach(x -> l.add(x.asString()));
        return l;
    }

    @Test
    void triageScoreMatchesTypeScriptOnEveryVector() {
        List<String> mismatches = new ArrayList<>();
        int n = 0;
        for (JsonNode t : golden.get("triage")) {
            n++;
            Vitals v = t.get("vitals").isNull() ? null : vitals(t.get("vitals"));
            int pain = t.get("painScore").asInt();
            TriageScoring.Result r = TriageScoring.score(v, pain);
            JsonNode o = t.get("out");
            boolean ok = r.score() == o.get("score").asInt() && r.acuity().db().equals(o.get("acuity").asString()) && r.label().equals(o.get("label").asString())
                    && r.triggers().equals(strings(o.get("triggers"))) && r.rationale().equals(o.get("rationale").asString())
                    && r.recommendedAction().equals(o.get("recommendedAction").asString());
            if (!ok && mismatches.size() < 5) mismatches.add("vector " + n + " in=" + t.get("vitals") + " pain=" + pain + "\n  expected=" + o + "\n  actual=" + r);
        }
        assertThat(n).isGreaterThan(2500);
        assertThat(mismatches).as("triage mismatches").isEmpty();
    }

    @Test
    void decisionSupportAlertsMatchTypeScriptOnEveryVector() {
        List<String> mismatches = new ArrayList<>();
        int n = 0, withAlerts = 0;
        for (JsonNode t : golden.get("cds")) {
            n++;
            List<ClinicalDecisionSupport.Alert> alerts = ClinicalDecisionSupport.evaluate(vitals(t.get("vitals")), t.get("age").asInt());
            JsonNode expected = t.get("out");
            if (!alerts.isEmpty()) withAlerts++;
            boolean ok = alerts.size() == expected.size();
            for (int i = 0; ok && i < alerts.size(); i++) {
                var a = alerts.get(i);
                JsonNode e = expected.get(i);
                ok = a.type().db().equals(e.get("type").asString()) && a.severity().db().equals(e.get("severity").asString()) && a.title().equals(e.get("title").asString())
                        && a.message().equals(e.get("message").asString()) && a.recommendation().equals(e.get("recommendation").asString())
                        && a.triggeredBy().equals(strings(e.get("triggeredBy")));
            }
            if (!ok && mismatches.size() < 5) mismatches.add("vector " + n + " in=" + t.get("vitals") + " age=" + t.get("age") + "\n  expected=" + expected + "\n  actual=" + alerts);
        }
        assertThat(n).isGreaterThan(1500);
        assertThat(withAlerts).as("vectors that raise at least one alert").isGreaterThan(500);
        assertThat(mismatches).as("CDS mismatches").isEmpty();
    }

    @Test
    void news2MatchesTypeScriptOnEveryVector() {
        List<String> mismatches = new ArrayList<>();
        int n = 0;
        for (JsonNode t : golden.get("news2")) {
            n++;
            JsonNode i = t.get("in");
            News2.Result r = News2.score(new News2.Input(i.get("respiratoryRate").asDouble(), i.get("spo2Pct").asDouble(), i.get("onSupplementalO2").asBoolean(), i.get("systolicBp").asDouble(),
                    i.get("heartRate").asDouble(), i.get("temperatureCelsius").asDouble(), News2.Avpu.valueOf(i.get("avpuLevel").asString())));
            JsonNode o = t.get("out");
            boolean ok = r.score() == o.get("score").asInt() && r.riskLevel().db().equals(o.get("riskLevel").asString()) && r.sepsisScreeningRequired() == o.get("sepsisScreeningRequired").asBoolean();
            if (!ok && mismatches.size() < 5) mismatches.add("vector " + n + " in=" + i + "\n  expected=" + o + "\n  actual=" + r);
        }
        assertThat(n).isEqualTo(2500);
        assertThat(mismatches).as("NEWS2 mismatches").isEmpty();
    }

    @Test
    void documentedQuirksArePreservedNotFixed() {
        // zero is treated as "not recorded" (JavaScript truthiness), exactly as in TypeScript
        assertThat(TriageScoring.score(new Vitals(0.0, 0.0, 0.0, 0.0, 0.0, 0.0), 0).acuity()).isEqualTo(TriageScoring.Acuity.ROUTINE);
        assertThat(TriageScoring.score(new Vitals(120.0, 72.0, 16.0, 36.6, 0.0, 100.0), 0).triggers()).containsExactly("Vital signs within normal physiological limits");
        // number formatting follows JavaScript: 38 not 38.0
        assertThat(TriageScoring.score(new Vitals(null, null, null, 39.5, null, null), 0).triggers()).containsExactly("Hyperpyrexia: Temp 39.5°C (≥39.5°C)");
        assertThat(ClinicalDecisionSupport.evaluate(new Vitals(100.0, 95.0, 22.0, 38.0, null, null), 30)).isNotEmpty();
    }
}
