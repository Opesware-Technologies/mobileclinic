package com.opeshealth.public_health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.public_health.domain.EpiStandard;
import com.opeshealth.public_health.domain.IdsrStandard;
import com.opeshealth.public_health.domain.MalariaStandard;
import com.opeshealth.public_health.domain.NcdStandard;
import com.opeshealth.public_health.domain.StdFields.Invalid;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Golden vectors computed by hand from the published definitions (cited in each domain class and docs/CERTIFICATION_REGISTER.md). */
class PublicHealthStandardsGoldenTest {
    // ---- WHO IDSR 3rd ed. ------------------------------------------------------------------------------------------------------
    @Test void isoWeeksFollowIso8601() {
        assertThat(IdsrStandard.isoWeek(LocalDate.of(2021, 1, 3))).isEqualTo(53);   // Sunday: still week 53 of 2020
        assertThat(IdsrStandard.isoYear(LocalDate.of(2021, 1, 3))).isEqualTo(2020);
        assertThat(IdsrStandard.isoWeek(LocalDate.of(2021, 1, 4))).isEqualTo(1);
        assertThat(IdsrStandard.isoYear(LocalDate.of(2024, 12, 30))).isEqualTo(2025);
    }

    @Test void historicalThresholds() {
        List<Long> h = List.of(2L, 4L, 4L, 4L, 5L, 5L, 7L, 9L);
        assertThat(IdsrStandard.mean(h)).isEqualTo(5.0);
        assertThat(IdsrStandard.thirdQuartile(h)).isEqualTo(5.5);            // type 7: pos 5.25 -> 5 + .25*(7-5)
        assertThat(IdsrStandard.sampleSd(h)).isCloseTo(2.1381, org.assertj.core.data.Offset.offset(0.0001));   // sqrt(32/7)
        var t = new IdsrStandard.Threshold("HISTORICAL", null, null, 1, 5, null, null, null);
        assertThat(IdsrStandard.evaluate("measles", 2024, 10, t, 5, 5, h).status()).isEqualTo("NORMAL");
        assertThat(IdsrStandard.evaluate("measles", 2024, 10, t, 6, 6, h).status()).isEqualTo("ALERT");       // > Q3 5.5
        assertThat(IdsrStandard.evaluate("measles", 2024, 10, t, 10, 10, h).status()).isEqualTo("EPIDEMIC");  // > 5 + 2*2.138 = 9.276
        assertThat(IdsrStandard.evaluate("measles", 2024, 10, t, 10, 10, List.of(1L, 2L)).status()).isEqualTo("INSUFFICIENT_DATA");
        assertThat(IdsrStandard.evaluate("measles", 2024, 10, t, 1, 1, List.of(0L, 0L, 0L, 0L, 0L)).status()).isEqualTo("INSUFFICIENT_DATA");   // no recorded history is not zero cases
    }

    @Test void singleCaseAlertAndMeningitisIncidence() {
        var cholera = IdsrStandard.disease("cholera").orElseThrow().defaultThreshold();
        assertThat(IdsrStandard.evaluate("cholera", 2024, 1, cholera, 0, 0, null).status()).isEqualTo("NORMAL");
        assertThat(IdsrStandard.evaluate("cholera", 2024, 1, cholera, 1, 1, null).status()).isEqualTo("ALERT");
        var mening = IdsrStandard.disease("meningitis").orElseThrow().defaultThreshold();
        var pop = new IdsrStandard.Threshold("INCIDENCE_PER_100K", 2.0, 5.0, 1, 5, 3.0, 10.0, 100_000L);
        assertThat(IdsrStandard.evaluate("meningitis", 2024, 5, pop, 2, 2, null).status()).isEqualTo("NORMAL");    // 2 per 100k
        assertThat(IdsrStandard.evaluate("meningitis", 2024, 5, pop, 3, 3, null).status()).isEqualTo("ALERT");     // 3 per 100k
        assertThat(IdsrStandard.evaluate("meningitis", 2024, 5, pop, 10, 10, null).status()).isEqualTo("EPIDEMIC");
        var small = new IdsrStandard.Threshold("INCIDENCE_PER_100K", 2.0, 5.0, 1, 5, 3.0, 10.0, 20_000L);
        assertThat(IdsrStandard.evaluate("meningitis", 2024, 5, small, 2, 2, null).status()).isEqualTo("ALERT");
        assertThat(IdsrStandard.evaluate("meningitis", 2024, 5, small, 5, 5, null).status()).isEqualTo("EPIDEMIC");
        assertThat(IdsrStandard.evaluate("meningitis", 2024, 5, mening, 1, 1, null).status()).isEqualTo("INSUFFICIENT_DATA");   // population not configured
    }

    @Test void caseValidationAndWeeklyAggregate() {
        var ok = IdsrStandard.validateCase(Map.of("diseaseCode", "measles", "classification", "confirmed", "onsetDate", "2024-03-05", "ageYears", 3, "outcome", "dead", "labConfirmed", true));
        assertThat(ok.eventDate()).isEqualTo(LocalDate.of(2024, 3, 5));
        assertThatThrownBy(() -> IdsrStandard.validateCase(Map.of("diseaseCode", "cholera", "classification", "probable", "onsetDate", "2024-03-05", "ageYears", 3))).isInstanceOf(Invalid.class);
        var rows = IdsrStandard.weekly(List.of(new IdsrStandard.CaseLine("measles", "suspected", 4, "alive"), new IdsrStandard.CaseLine("measles", "confirmed", 4, "dead"),
                new IdsrStandard.CaseLine("measles", "confirmed", 5, "alive")));
        var u5 = rows.stream().filter(r -> r.diseaseCode().equals("measles") && r.ageBand().equals("under5")).findFirst().orElseThrow();
        var o5 = rows.stream().filter(r -> r.diseaseCode().equals("measles") && r.ageBand().equals("over5")).findFirst().orElseThrow();
        assertThat(u5.cases()).isEqualTo(2); assertThat(u5.deaths()).isEqualTo(1); assertThat(u5.confirmed()).isEqualTo(1);
        assertThat(o5.cases()).isEqualTo(1);   // age 5 is in the 5-and-over band
        assertThat(rows).hasSize(IdsrStandard.CATALOGUE.size() * 2);
    }

    // ---- WHO malaria -----------------------------------------------------------------------------------------------------------
    @Test void malariaClassification() {
        var unc = MalariaStandard.validate(Map.of("visitDate", "2024-05-02", "ageYears", 7, "testMethod", "rdt", "testResult", "positive", "species", "p_falciparum",
                "treatment", Map.of("drug", "per national guideline", "startDate", "2024-05-02", "doseText", "as prescribed")));
        assertThat(unc.classification()).isEqualTo("uncomplicated");
        var sev = MalariaStandard.validate(Map.of("visitDate", "2024-05-02", "ageYears", 2, "testMethod", "microscopy", "testResult", "positive", "species", "p_falciparum", "parasiteDensityPerUl", 250000, "severeCriteria", List.of("prostration")));
        assertThat(sev.classification()).isEqualTo("severe");
        assertThat(MalariaStandard.validate(Map.of("visitDate", "2024-05-02", "ageYears", 2, "testMethod", "none", "testResult", "not_done")).classification()).isEqualTo("suspected");
        assertThatThrownBy(() -> MalariaStandard.validate(Map.of("visitDate", "2024-05-02", "ageYears", 2, "testMethod", "rdt", "testResult", "negative", "severity", "severe", "severeCriteria", List.of("shock")))).isInstanceOf(Invalid.class);
        assertThatThrownBy(() -> MalariaStandard.validate(Map.of("visitDate", "2024-05-02", "ageYears", 2, "testMethod", "rdt", "testResult", "positive"))).isInstanceOf(Invalid.class);   // species required
        assertThatThrownBy(() -> MalariaStandard.validate(Map.of("visitDate", "2024-05-02", "ageYears", 2, "testMethod", "rdt", "testResult", "positive", "species", "mixed", "severity", "uncomplicated", "severeCriteria", List.of("jaundice")))).isInstanceOf(Invalid.class);
    }

    @Test void malariaMonthlyTestPositivity() {
        var lines = List.of(new MalariaStandard.Line("uncomplicated", "p_falciparum", "rdt", "positive", 3, "indigenous", "unknown", "recovered"),
                new MalariaStandard.Line("severe", "p_falciparum", "microscopy", "positive", 30, "imported", "trimester_2", "died"),
                new MalariaStandard.Line("not_malaria", "none", "rdt", "negative", 9, "unknown", "unknown", "unknown"),
                new MalariaStandard.Line("suspected", "none", "none", "not_done", 9, "unknown", "unknown", "unknown"));
        var s = MalariaStandard.summarise(YearMonth.of(2024, 5), lines);
        assertThat(s.tested()).isEqualTo(3); assertThat(s.confirmed()).isEqualTo(2);
        assertThat(s.testPositivityRate()).isEqualByComparingTo("0.6667");
        assertThat(s.severe()).isEqualTo(1); assertThat(s.deaths()).isEqualTo(1); assertThat(s.pregnantConfirmed()).isEqualTo(1);
        assertThat(s.byAgeBand()).containsEntry("under5", 1L).containsEntry("over5", 1L);
    }

    // ---- WHO/ISH, ADA, WHO STEPS -----------------------------------------------------------------------------------------------
    @Test void whoIshCategories() {
        assertThat(NcdStandard.bpCategory(118, 78)).isEqualTo("optimal");
        assertThat(NcdStandard.bpCategory(125, 78)).isEqualTo("normal");
        assertThat(NcdStandard.bpCategory(135, 80)).isEqualTo("high_normal");
        assertThat(NcdStandard.bpCategory(139, 89)).isEqualTo("high_normal");
        assertThat(NcdStandard.bpCategory(140, 85)).isEqualTo("isolated_systolic_hypertension");
        assertThat(NcdStandard.bpCategory(150, 95)).isEqualTo("grade_1_hypertension");
        assertThat(NcdStandard.bpCategory(130, 100)).isEqualTo("grade_2_hypertension");   // higher of the two
        assertThat(NcdStandard.bpCategory(170, 85)).isEqualTo("isolated_systolic_hypertension");   // SBP >= 140 with DBP < 90 is its own WHO/ISH class
        assertThat(NcdStandard.bpCategory(165, 95)).isEqualTo("grade_2_hypertension");
        assertThat(NcdStandard.bpCategory(180, 100)).isEqualTo("grade_3_hypertension");
        assertThat(NcdStandard.hypertensive(140, 80)).isTrue();
        assertThat(NcdStandard.hypertensive(139, 89)).isFalse();
    }

    @Test void stepsMeanOfSecondAndThirdReading() {
        var bp = NcdStandard.meanBp(List.of(new int[] {160, 100}, new int[] {150, 90}, new int[] {140, 90}));
        assertThat(bp.sys()).isEqualTo(145); assertThat(bp.dia()).isEqualTo(90);
        assertThat(NcdStandard.hypertensionControl(NcdStandard.meanBp(List.of(new int[] {139, 89})))).isEqualTo("controlled");
        assertThat(NcdStandard.hypertensionControl(NcdStandard.meanBp(List.of(new int[] {140, 80})))).isEqualTo("uncontrolled");
    }

    @Test void glycaemicCriteria() {
        var mmol = NcdStandard.toMmolPerL(new BigDecimal("126"), "mg/dL");
        assertThat(mmol).isEqualByComparingTo("7.0");                                      // 126 mg/dL is the ADA/WHO cut-point
        assertThat(NcdStandard.glycaemicCategory(mmol, null, "WHO")).isEqualTo("diabetes");
        assertThat(NcdStandard.toNgsp(new BigDecimal("48"), "mmol/mol")).isEqualByComparingTo("6.5");
        assertThat(NcdStandard.glycaemicCategory(null, new BigDecimal("6.5"), "ADA")).isEqualTo("diabetes");
        assertThat(NcdStandard.glycaemicCategory(new BigDecimal("6.0"), null, "WHO")).isEqualTo("normal");
        assertThat(NcdStandard.glycaemicCategory(new BigDecimal("6.1"), null, "WHO")).isEqualTo("intermediate_hyperglycaemia");
        assertThat(NcdStandard.glycaemicCategory(new BigDecimal("5.6"), null, "ADA")).isEqualTo("prediabetes");
        assertThat(NcdStandard.glycaemicCategory(null, new BigDecimal("5.7"), "ADA")).isEqualTo("prediabetes");
        assertThat(NcdStandard.glycaemicCategory(null, new BigDecimal("5.7"), "WHO")).isEqualTo("normal");
        assertThat(NcdStandard.diabetesControl(null, new BigDecimal("6.9"))).isEqualTo("controlled");
        assertThat(NcdStandard.diabetesControl(null, new BigDecimal("7.0"))).isEqualTo("uncontrolled");
        assertThat(NcdStandard.diabetesControl(new BigDecimal("7.2"), null)).isEqualTo("controlled");
        assertThat(NcdStandard.diabetesControl(new BigDecimal("7.3"), null)).isEqualTo("uncontrolled");
        assertThat(NcdStandard.bmiClass(NcdStandard.bmi(new BigDecimal("70"), new BigDecimal("175")))).isEqualTo("normal");   // 22.9
        assertThat(NcdStandard.bmiClass(new BigDecimal("30.0"))).isEqualTo("obese");
    }

    @Test void visitControlStatusForBothConditions() {
        var enrol = LocalDate.of(2024, 1, 10);
        var r = NcdStandard.validateVisit(Map.of("visitDate", "2024-02-10", "bpReadings", List.of(Map.of("systolic", 132, "diastolic", 84)), "hba1c", Map.of("value", 8.1, "unit", "%")), "both", enrol, "WHO");
        assertThat(r.htnControl()).isEqualTo("controlled"); assertThat(r.dmControl()).isEqualTo("uncontrolled");
        assertThat(r.validated().status()).isEqualTo("uncontrolled");
        assertThat(r.validated().classification()).isEqualTo("high_normal");
        assertThatThrownBy(() -> NcdStandard.validateVisit(Map.of("visitDate", "2023-12-01"), "both", enrol, "WHO")).isInstanceOf(Invalid.class);
    }

    // ---- WHO EPI ---------------------------------------------------------------------------------------------------------------
    @Test void epiDueOverdueGolden() {
        LocalDate dob = LocalDate.of(2024, 1, 1);
        var s = EpiStandard.DEFAULT_SCHEDULE;
        var at6w = EpiStandard.calculate(s, dob, LocalDate.of(2024, 2, 12), List.of(), false, 28);
        assertThat(status(at6w, "DTP-HEPB-HIB", 1)).isEqualTo("DUE");                  // 6 weeks
        assertThat(status(at6w, "DTP-HEPB-HIB", 2)).isEqualTo("UPCOMING");
        assertThat(status(at6w, "HEPB", 1)).isEqualTo("OVERDUE");                       // birth dose window ended after 24 hours
        assertThat(status(at6w, "MCV", 1)).isEqualTo("UPCOMING");                       // 9 months = 2024-10-01
        assertThat(at6w.stream().anyMatch(i -> i.vaccine().equals("YF"))).isFalse();   // conditional excluded
        var given = List.of(new EpiStandard.Given("DTP-HEPB-HIB", 1, LocalDate.of(2024, 2, 12)));
        var d = EpiStandard.calculate(s, dob, LocalDate.of(2024, 3, 11), given, false, 28);
        assertThat(status(d, "DTP-HEPB-HIB", 1)).isEqualTo("GIVEN");
        assertThat(status(d, "DTP-HEPB-HIB", 2)).isEqualTo("DUE");                      // 10 weeks = 2024-03-11, interval 28 days met
        assertThat(status(EpiStandard.calculate(s, dob, LocalDate.of(2024, 4, 7), given, false, 28), "DTP-HEPB-HIB", 2)).isEqualTo("DUE");       // last day before grace ends
        assertThat(status(EpiStandard.calculate(s, dob, LocalDate.of(2024, 4, 8), given, false, 28), "DTP-HEPB-HIB", 2)).isEqualTo("OVERDUE");
        // late first dose pushes the second by the 28 day minimum interval
        var late = List.of(new EpiStandard.Given("DTP-HEPB-HIB", 1, LocalDate.of(2024, 3, 1)));
        var l = EpiStandard.calculate(s, dob, LocalDate.of(2024, 3, 20), late, false, 28).stream().filter(i -> i.vaccine().equals("DTP-HEPB-HIB") && i.dose() == 2).findFirst().orElseThrow();
        assertThat(l.dueFrom()).isEqualTo(LocalDate.of(2024, 3, 29));
        // MCV2 has a window 15-18 months: overdue the day after 18 months (2025-07-01)
        var mcv2a = EpiStandard.calculate(s, dob, LocalDate.of(2025, 7, 1), List.of(), false, 28);
        var mcv2b = EpiStandard.calculate(s, dob, LocalDate.of(2025, 7, 2), List.of(), false, 28);
        assertThat(status(mcv2a, "MCV", 2)).isEqualTo("DUE"); assertThat(status(mcv2b, "MCV", 2)).isEqualTo("OVERDUE");
        assertThatThrownBy(() -> EpiStandard.calculate(s, dob, LocalDate.of(2023, 1, 1), List.of(), false, 28)).isInstanceOf(Invalid.class);
    }

    @Test void scheduleOverrideRoundTripAndColdChain() {
        var again = EpiStandard.fromMaps(new java.util.ArrayList<>(EpiStandard.toMaps(EpiStandard.DEFAULT_SCHEDULE)));
        assertThat(again).isEqualTo(EpiStandard.DEFAULT_SCHEDULE);
        var codes = java.util.Set.of("BCG", "MCV");
        var ok = EpiStandard.validateStockLog(Map.of("vaccine", "MCV", "movementDate", "2024-06-01", "movementType", "received", "quantityDoses", 100, "lotNumber", "L1", "expiryDate", "2025-06-01", "tempMinC", 2, "tempMaxC", 8, "vvmStage", 1), codes);
        assertThat(ok.data().get("temperatureExcursion")).isEqualTo(false);
        var heat = EpiStandard.validateStockLog(Map.of("vaccine", "MCV", "movementDate", "2024-06-01", "movementType", "wastage", "quantityDoses", 10, "lotNumber", "L1", "expiryDate", "2025-06-01", "tempMaxC", 8.5, "wastageReason", "heat_exposure"), codes);
        assertThat(heat.status()).isEqualTo("excursion");
        assertThatThrownBy(() -> EpiStandard.validateStockLog(Map.of("vaccine", "MCV", "movementDate", "2024-06-01", "movementType", "wastage", "quantityDoses", 10, "lotNumber", "L1", "expiryDate", "2025-06-01"), codes)).isInstanceOf(Invalid.class);
        assertThatThrownBy(() -> EpiStandard.validateStockLog(Map.of("vaccine", "XXX", "movementDate", "2024-06-01", "movementType", "issued", "quantityDoses", 1, "lotNumber", "L1", "expiryDate", "2025-06-01"), codes)).isInstanceOf(Invalid.class);
    }

    private static String status(List<EpiStandard.DueItem> items, String vaccine, int dose) {
        return items.stream().filter(i -> i.vaccine().equals(vaccine) && i.dose() == dose).findFirst().orElseThrow().status();
    }
}
