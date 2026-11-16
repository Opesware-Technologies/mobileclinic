package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.opeshealth.outpatient_clinical.domain.ClinicalValidationException;
import com.opeshealth.outpatient_clinical.domain.scores.ClinicalScores;
import com.opeshealth.outpatient_clinical.domain.scores.ClinicalScores.*;
import org.junit.jupiter.api.Test;

/** Golden vectors for the published scores (values re-derived by hand from the printed tables; the renal equations also checked against an independent implementation). */
class ClinicalScoresGoldenTest {
    @Test void gcsSumsAndBands() {
        assertThat(ClinicalScores.gcs(4, 5, 6).total()).isEqualTo(15);
        assertThat(ClinicalScores.gcs(1, 1, 1).total()).isEqualTo(3);
        assertThat(ClinicalScores.gcs(3, 3, 5).interpretation()).startsWith("moderate");
        assertThat(ClinicalScores.gcs(2, 2, 4).interpretation()).startsWith("severe");
        assertThat(ClinicalScores.gcs(4, 5, 6).review()).contains("Clinician review required");
        assertThatThrownBy(() -> ClinicalScores.gcs(5, 1, 1)).isInstanceOf(ClinicalValidationException.class);
    }

    @Test void qsofaCountsThreeCriteriaAtPublishedBoundaries() {
        assertThat(ClinicalScores.qsofa(22, 100, 15, null).total()).isEqualTo(2);      // RR >= 22, SBP <= 100
        assertThat(ClinicalScores.qsofa(21, 101, 15, null).total()).isEqualTo(0);
        assertThat(ClinicalScores.qsofa(24, 90, 14, null).total()).isEqualTo(3);
        assertThat(ClinicalScores.qsofa(24, 120, null, false).total()).isEqualTo(1);
        assertThatThrownBy(() -> ClinicalScores.qsofa(20, 120, null, null)).isInstanceOf(ClinicalValidationException.class);
    }

    @Test void curb65() {
        assertThat(ClinicalScores.curb65(false, 7.0, 29, 90, 61, 64).total()).isEqualTo(0);   // all at the "not met" side of each boundary
        assertThat(ClinicalScores.curb65(true, 7.1, 30, 89, 70, 65).total()).isEqualTo(5);
        var r = ClinicalScores.curb65(false, 5, 20, 120, 60, 70);                             // DBP <= 60 and age >= 65
        assertThat(r.total()).isEqualTo(2);
        assertThat(r.interpretation()).startsWith("group 2");
    }

    @Test void sofaGolden() {
        var a = ClinicalScores.sofa(new SofaInput(150.0, true, 80.0, 2.5, 60.0, Vasopressor.NOREPINEPHRINE, 0.15, 11, 2.5, null));
        assertThat(a.components()).containsEntry("respiration", 3).containsEntry("coagulation", 2).containsEntry("liver", 2)
                .containsEntry("cardiovascular", 4).containsEntry("cns", 2).containsEntry("renal", 2);
        assertThat(a.total()).isEqualTo(15);
        var b = ClinicalScores.sofa(new SofaInput(350.0, false, 160.0, 1.0, 65.0, Vasopressor.NONE, null, 15, 1.0, null));
        assertThat(b.total()).isEqualTo(2);
        var c = ClinicalScores.sofa(new SofaInput(80.0, false, null, null, null, null, null, null, null, 150.0));
        assertThat(c.components()).containsEntry("respiration", 2).containsEntry("renal", 4);   // no support caps respiration at 2; urine < 200 mL/day = 4
        assertThat(c.notes()).anyMatch(n -> n.contains("Not scored"));
        assertThat(ClinicalScores.sofa(new SofaInput(null, null, null, null, 80.0, Vasopressor.DOPAMINE, 5.0, null, null, null)).total()).isEqualTo(2);
        assertThat(ClinicalScores.sofa(new SofaInput(null, null, null, null, 80.0, Vasopressor.DOPAMINE, 15.1, null, null, null)).total()).isEqualTo(4);
        assertThatThrownBy(() -> ClinicalScores.sofa(new SofaInput(null, null, null, null, null, null, null, null, null, null))).isInstanceOf(ClinicalValidationException.class);
    }

    @Test void apacheIiNormalPatientAndSickPatient() {
        var normal = new ApacheInput(37.0, 90.0, 80.0, 16.0, 0.21, 90.0, null, 7.40, null, 140.0, 4.0, 1.0, false, 40.0, 8.0, 15, 50, false, null);
        var n = ClinicalScores.apacheII(normal);
        assertThat(n.components().get("acutePhysiologyScore")).isZero();
        assertThat(n.total()).isEqualTo(2);                                                    // age 45-54 = 2
        var sick = new ApacheInput(39.2, 55.0, 120.0, 30.0, 0.6, null, 400.0, 7.28, null, 118.0, 6.2, 2.2, true, 52.0, 22.0, 10, 68, true, "emergency_postoperative");
        var s = ClinicalScores.apacheII(sick);
        assertThat(s.components()).containsEntry("temperature", 3).containsEntry("meanArterialPressure", 2).containsEntry("heartRate", 2).containsEntry("respiratoryRate", 1)
                .containsEntry("oxygenation", 3).containsEntry("acidBase", 2).containsEntry("sodium", 3).containsEntry("potassium", 3)
                .containsEntry("creatinine", 6).containsEntry("haematocrit", 2).containsEntry("whiteBloodCells", 2).containsEntry("glasgowComaScale", 5)
                .containsEntry("acutePhysiologyScore", 34).containsEntry("agePoints", 5).containsEntry("chronicHealthPoints", 5);
        assertThat(s.total()).isEqualTo(44);
        assertThatThrownBy(() -> ClinicalScores.apacheII(new ApacheInput(37.0, 90.0, 80.0, 16.0, 0.6, null, null, 7.4, null, 140.0, 4.0, 1.0, false, 40.0, 8.0, 15, 50, false, null)))
                .hasMessageContaining("aaDO2");
    }

    @Test void apacheIiBicarbonateIsUsedWithoutABloodGas() {
        var r = ClinicalScores.apacheII(new ApacheInput(37.0, 90.0, 80.0, 16.0, 0.21, 90.0, null, null, 16.0, 140.0, 4.0, 1.0, false, 40.0, 8.0, 15, 30, false, null));
        assertThat(r.components()).containsEntry("acidBase", 3);
    }

    @Test void renalEquations() {
        assertThat(ClinicalScores.ckdEpi2021(50, 1.0, false).value()).isCloseTo(91.69, within(0.05));
        assertThat(ClinicalScores.ckdEpi2021(60, 0.6, true).value()).isCloseTo(102.69, within(0.05));
        assertThat(ClinicalScores.ckdEpi2021(70, 2.0, false).value()).isCloseTo(35.24, within(0.05));
        assertThat(ClinicalScores.ckdEpi2021(30, 0.9, false).value()).isCloseTo(117.83, within(0.05));
        assertThat(ClinicalScores.cockcroftGault(60, 80, 1.2, false).value()).isCloseTo(74.07, within(0.01));
        assertThat(ClinicalScores.cockcroftGault(70, 60, 1.5, true).value()).isCloseTo(33.06, within(0.01));
        assertThat(ClinicalScores.ckdEpi2021(50, 1.0, false).standard()).contains("2021");
        assertThatThrownBy(() -> ClinicalScores.ckdEpi2021(10, 1.0, false)).isInstanceOf(ClinicalValidationException.class);
    }
}
