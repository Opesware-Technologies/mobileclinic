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

    /** D1006: a recorded 0 is a recorded value now (it was ignored in TypeScript). Vectors that contain a zero vital are covered by the dedicated tests below, not by parity. */
    private static boolean hasZero(JsonNode vitals) {
        if (vitals == null || vitals.isNull()) return false;
        for (JsonNode f : vitals) if (f.isNumber() && f.asDouble() == 0.0) return true;
        return false;
    }

    private static List<String> strings(JsonNode arr) {
        List<String> l = new ArrayList<>();
        arr.forEach(x -> l.add(x.asString()));
        return l;
    }

    @Test
    void triageScoreMatchesTypeScriptOnEveryVector() {
        List<String> mismatches = new ArrayList<>();
        int n = 0, zeroSkipped = 0;
        for (JsonNode t : golden.get("triage")) {
            n++;
            if (hasZero(t.get("vitals"))) { zeroSkipped++; continue; }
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
        assertThat(zeroSkipped).as("only the zero-vital vectors are excluded").isLessThan(n / 2);
        assertThat(mismatches).as("triage mismatches").isEmpty();
    }

    @Test
    void decisionSupportAlertsMatchTypeScriptOnEveryVector() {
        List<String> mismatches = new ArrayList<>();
        int n = 0, withAlerts = 0;
        for (JsonNode t : golden.get("cds")) {
            n++;
            if (hasZero(t.get("vitals"))) continue;                                  // D1006
            List<ClinicalDecisionSupport.Alert> alerts = ClinicalDecisionSupport.evaluate(vitals(t.get("vitals")), t.get("age").asInt());
            JsonNode expected = t.get("out");
            if (!alerts.isEmpty()) withAlerts++;
            boolean ok = alerts.size() == expected.size();
            for (int i = 0; ok && i < alerts.size(); i++) {
                var a = alerts.get(i);
                JsonNode e = expected.get(i);
                ok = a.type().db().equals(e.get("type").asString()) && a.severity().db().equals(e.get("severity").asString()) && a.title().equals(e.get("title").asString())
                        && a.message().equals(e.get("message").asString().replace("mmHg). risk of end-organ damage.", "mmHg); risk of end-organ damage.")) /* D1007 */ && a.recommendation().equals(e.get("recommendation").asString())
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
    void zeroIsARecordedValueNotMissing() {
        // D1006: 0 is distinguishable from "not recorded" (null). The existing thresholds apply to the recorded 0.
        assertThat(TriageScoring.score(new Vitals(null, null, null, null, null, null), 0).acuity()).isEqualTo(TriageScoring.Acuity.ROUTINE);   // nothing recorded
        var zeroSpo2 = TriageScoring.score(new Vitals(null, null, null, null, 0.0, null), 0);
        assertThat(zeroSpo2.acuity()).isEqualTo(TriageScoring.Acuity.EMERGENCY);
        assertThat(zeroSpo2.triggers()).containsExactly("Critical Hypoxemia: SpO2 0% (<90%)");
        assertThat(TriageScoring.score(new Vitals(0.0, null, null, null, null, null), 0).conditions()).containsExactly(TriageScoring.Condition.CIRCULATORY_SHOCK);
        assertThat(ClinicalDecisionSupport.evaluate(new Vitals(null, null, null, null, 0.0, null), 30)).extracting(ClinicalDecisionSupport.Alert::title).containsExactly("Critical Hypoxia Detected");
    }

    @Test
    void emergencyOverrideUsesCodedConditionsNotEnglishText() {
        // the override fires from the coded conditions: each coded condition forces EMERGENCY even when the total score alone would not
        assertThat(TriageScoring.score(new Vitals(null, null, null, 39.5, null, null), 0).acuity()).isEqualTo(TriageScoring.Acuity.EMERGENCY);                 // score 3 + HYPERPYREXIA
        assertThat(TriageScoring.score(new Vitals(null, null, null, 39.5, null, null), 0).conditions()).containsExactly(TriageScoring.Condition.HYPERPYREXIA);
        assertThat(TriageScoring.score(new Vitals(null, null, null, null, null, 350.0), 0).conditions()).containsExactly(TriageScoring.Condition.HYPERGLYCEMIC_CRISIS);
        // a non-critical condition whose English trigger text happens to contain a keyword does not override: severe tachycardia (score 3) stays URGENT
        var tachy = TriageScoring.score(new Vitals(null, 140.0, null, null, null, null), 0);
        assertThat(tachy.conditions()).isEmpty();
        assertThat(tachy.acuity()).isEqualTo(TriageScoring.Acuity.URGENT);
    }

    @Test
    void everyAlertSaysClinicianReviewRequired() {
        var alerts = ClinicalDecisionSupport.evaluate(new Vitals(200.0, 130.0, 24.0, 39.0, 85.0, 400.0), 30);
        assertThat(alerts).hasSizeGreaterThan(3).allSatisfy(a -> assertThat(a.notice()).startsWith("Clinician review required").contains("not a treatment order"));
        assertThat(alerts).filteredOn(a -> a.type() == ClinicalDecisionSupport.Type.HYPERTENSION).singleElement()
                .satisfies(a -> assertThat(a.message()).isEqualTo("SBP is critically high (200 mmHg); risk of end-organ damage."));
    }

    @Test
    void documentedQuirksArePreservedNotFixed() {
        // number formatting follows JavaScript: 38 not 38.0
        assertThat(TriageScoring.score(new Vitals(null, null, null, 39.5, null, null), 0).triggers()).containsExactly("Hyperpyrexia: Temp 39.5°C (≥39.5°C)");
        assertThat(ClinicalDecisionSupport.evaluate(new Vitals(100.0, 95.0, 22.0, 38.0, null, null), 30)).isNotEmpty();
    }
}
