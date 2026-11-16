package com.opeshealth.orders_medication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.orders_medication.domain.safety.MedicationSafetyEngine;
import com.opeshealth.orders_medication.domain.safety.MedicationSafetyEngine.*;
import com.opeshealth.orders_medication.domain.safety.SafetyDataset;
import com.opeshealth.orders_medication.domain.safety.SafetyDataset.Code;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Synthetic codes only (no real pharmacology): the engine and the validation of the interchange shape. */
class MedicationSafetyEngineTest {
    private static final JsonMapper J = JsonMapper.builder().build();
    private static final String DS = """
        {"schema":"opes.medication-safety.dataset/1","source":"Synthetic test publisher","sourceVersion":"t1","licence":"test",
         "interactions":[{"a":{"system":"RxNorm","code":"1001"},"b":{"system":"RxNorm","code":"1002"},"severity":"major","harmCategory":"F","mechanism":"synthetic","management":"synthetic"}],
         "allergyGroups":[{"allergen":{"system":"RxNorm","code":"2001"},"crossReactive":[{"system":"ATC","code":"J01C"}],"reaction":"synthetic"}],
         "therapeuticClasses":[{"id":"C1","name":"synthetic class","members":[{"system":"RxNorm","code":"3001"},{"system":"RxNorm","code":"3002"}]}],
         "maxDailyDoses":[{"drug":{"system":"RxNorm","code":"4001"},"unit":"mg","maxPerDay":100,"population":"adult"}],
         "renalRules":[{"drug":{"system":"RxNorm","code":"5001"},"egfrBelow":30,"action":"avoid","note":"synthetic"}]}""";

    private static Code rx(String c) { return new Code("RxNorm", c); }
    private static Line l(String c, Double d) { return new Line(rx(c), d, d == null ? null : "mg"); }
    private static SafetyDataset.Parsed ds() { return SafetyDataset.parse(J.readTree(DS)); }
    private static Result run(List<Line> p, List<Line> cur, List<Code> al, Double egfr) { return MedicationSafetyEngine.check(ds(), new Request(p, cur, al, egfr, "adult")); }
    private static boolean has(Result r, String type) { return r.findings().stream().anyMatch(f -> f.type().equals(type)); }

    @Test void interactionBothDirectionsAndAgainstCurrentMeds() {
        assertThat(has(run(List.of(l("1001", null)), List.of(l("1002", null)), List.of(rx("9")), null), "interaction")).isTrue();
        assertThat(has(run(List.of(l("1002", null)), List.of(l("1001", null)), List.of(rx("9")), null), "interaction")).isTrue();
        assertThat(has(run(List.of(l("1001", null)), List.of(l("7777", null)), List.of(rx("9")), null), "interaction")).isFalse();
    }
    @Test void allergyDirectAndCrossReactiveByAtcPrefix() {
        assertThat(has(run(List.of(l("2001", null)), List.of(), List.of(rx("2001")), null), "allergy")).isTrue();
        var atc = new Line(new Code("ATC", "J01CA04"), null, null);
        assertThat(has(MedicationSafetyEngine.check(ds(), new Request(List.of(atc), List.of(), List.of(rx("2001")), null, null)), "allergy_cross_reactivity")).isTrue();
    }
    @Test void noAllergyListIsReportedAsNotChecked() {
        assertThat(run(List.of(l("1", null)), List.of(), List.of(), null).notChecked()).anyMatch(s -> s.startsWith("allergy"));
    }
    @Test void duplicateTherapySameCodeAndSameClass() {
        assertThat(has(run(List.of(l("3001", null)), List.of(l("3002", null)), List.of(rx("9")), null), "duplicate_therapy")).isTrue();
        assertThat(has(run(List.of(l("8", null)), List.of(l("8", null)), List.of(rx("9")), null), "duplicate_therapy")).isTrue();
    }
    @Test void maxDailyDoseSumsCurrentAndProposed() {
        assertThat(has(run(List.of(l("4001", 60.0)), List.of(l("4001", 50.0)), List.of(rx("9")), null), "max_daily_dose")).isTrue();
        assertThat(has(run(List.of(l("4001", 60.0)), List.of(l("4001", 40.0)), List.of(rx("9")), null), "max_daily_dose")).isFalse();
        var wrongUnit = MedicationSafetyEngine.check(ds(), new Request(List.of(new Line(rx("4001"), 500.0, "g")), List.of(), List.of(rx("9")), null, "adult"));
        assertThat(has(wrongUnit, "max_daily_dose")).isTrue();            // 500 g = 500000 mg, converted exactly
        var gram = new Line(rx("4001"), 0.05, "g");
        assertThat(has(run(List.of(l("4001", 60.0)), List.of(gram), List.of(rx("9")), null), "max_daily_dose")).isTrue();   // 60 mg + 50 mg
        var small = new Line(rx("4001"), 0.03, "g");
        var ok = run(List.of(l("4001", 60.0)), List.of(small), List.of(rx("9")), null);                                       // 60 + 30 = 90
        assertThat(has(ok, "max_daily_dose")).isFalse(); assertThat(ok.notChecked()).noneMatch(s -> s.startsWith("max daily dose"));
    }
    @Test void missingDoseOrUnsupportedUnitOnAMatchingLineIsReportedNotSilentlyDropped() {
        var noDose = run(List.of(l("4001", 60.0)), List.of(new Line(rx("4001"), null, null)), List.of(rx("9")), null);
        assertThat(has(noDose, "max_daily_dose")).isFalse();
        assertThat(noDose.notChecked()).anyMatch(s -> s.contains("max daily dose") && s.contains("required"));
        var iu = run(List.of(l("4001", 60.0)), List.of(new Line(rx("4001"), 5.0, "IU")), List.of(rx("9")), null);
        assertThat(has(iu, "max_daily_dose")).isFalse();
        assertThat(iu.notChecked()).anyMatch(s -> s.contains("cannot be converted"));
        var over = run(List.of(l("4001", 90.0)), List.of(l("4001", 20.0), new Line(rx("4001"), 5.0, "IU")), List.of(rx("9")), null);
        assertThat(has(over, "max_daily_dose")).isTrue();                  // convertible part alone already exceeds
        assertThat(over.notChecked()).anyMatch(s -> s.contains("cannot be converted"));
    }
    @Test void renalHook() {
        assertThat(has(run(List.of(l("5001", 1.0)), List.of(), List.of(rx("9")), 25.0), "renal_adjustment")).isTrue();
        assertThat(has(run(List.of(l("5001", 1.0)), List.of(), List.of(rx("9")), 45.0), "renal_adjustment")).isFalse();
        assertThat(run(List.of(l("5001", 1.0)), List.of(), List.of(rx("9")), null).notChecked()).anyMatch(s -> s.contains("eGFR not supplied"));
        assertThat(run(List.of(l("5001", 1.0)), List.of(), List.of(rx("9")), 25.0).review()).contains("Clinician review required");
    }
    @Test void validationRejectsBadShapes() {
        assertThatThrownBy(() -> SafetyDataset.parse(J.readTree("{\"schema\":\"x\"}"))).isInstanceOf(SafetyDataset.Invalid.class);
        var bad = DS.replace("\"severity\":\"major\"", "\"severity\":\"huge\"").replace("\"code\":\"1001\"", "\"code\":\"abc\"");
        var e = (SafetyDataset.Invalid) org.junit.jupiter.api.Assertions.assertThrows(SafetyDataset.Invalid.class, () -> SafetyDataset.parse(J.readTree(bad)));
        assertThat(e.errors()).anyMatch(s -> s.contains("severity")).anyMatch(s -> s.contains("RxNorm"));
        var noLicence = DS.replace("\"licence\":\"test\"", "\"licence\":\"\"");
        assertThatThrownBy(() -> SafetyDataset.parse(J.readTree(noLicence))).hasMessageContaining("licence");
    }
}
