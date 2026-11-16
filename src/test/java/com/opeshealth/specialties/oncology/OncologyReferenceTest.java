package com.opeshealth.specialties.oncology;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.specialties.domain.oncology.OncologyReference;
import com.opeshealth.specialties.domain.oncology.OncologyReference.Rule;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Matching, grade-bound and ICD-O FORMAT rules over SYNTHETIC rows ("G-A" etc. are not real stage groups). */
class OncologyReferenceTest {
    private static final List<Rule> RULES = List.of(new Rule(1, "T1", "N0", "M0", "G-A"), new Rule(2, "*", "N0", "M0", "G-B"), new Rule(3, "*", "*", "M1", "G-Z"), new Rule(4, "T1", "*", "*", "G-C"));

    @Test
    void mostSpecificRuleWinsThenLowestSequence() {
        assertThat(OncologyReference.group(RULES, "T1", "N0", "M0")).contains("G-A");
        assertThat(OncologyReference.group(RULES, "T2", "N0", "M0")).contains("G-B");
        assertThat(OncologyReference.group(RULES, "T1", "N1", "M0")).contains("G-C");
    }

    @Test
    void tieOnSpecificityGoesToTheLowestSequence() {
        assertThat(OncologyReference.group(RULES, "T9", "N9", "M1")).contains("G-Z");
        assertThat(OncologyReference.group(RULES, "T1", "N1", "M1")).contains("G-Z");   // rule 3 (M1) and rule 4 (T1) are equally specific: the lower sequence wins
        assertThat(OncologyReference.group(List.of(new Rule(7, "*", "N1", "*", "late"), new Rule(2, "T1", "*", "*", "early")), "T1", "N1", "M0")).contains("early");
    }

    @Test
    void noMatchingRowIsEmptyNeverGuessed() {
        assertThat(OncologyReference.group(RULES, "T9", "N9", "M0")).isEmpty();
    }

    @Test
    void validatesImportedRules() {
        assertThat(OncologyReference.validateRules(RULES)).isNull();
        assertThat(OncologyReference.validateRules(List.of())).contains("at least 1");
        assertThat(OncologyReference.validateRules(List.of(new Rule(1, "T 1", "N0", "M0", "x")))).contains("t, n and m");
        assertThat(OncologyReference.validateRules(List.of(new Rule(1, "T1", "N0", "M0", " ")))).contains("stageGroup");
    }

    @Test
    void gradeBoundsMustBeIncreasingOneToFive() {
        assertThat(OncologyReference.parseGrades(List.of(1, 2, 3))).containsExactly(1, 2, 3);
        assertThat(OncologyReference.parseGrades(List.of(3, 2))).isNull();
        assertThat(OncologyReference.parseGrades(List.of(0, 1))).isNull();
        assertThat(OncologyReference.parseGrades(List.of(1, 6))).isNull();
        assertThat(OncologyReference.parseGrades(List.of())).isNull();
    }

    @Test
    void icdoFormat() {
        assertThat(OncologyReference.topography("C50.9").valid()).isTrue();
        assertThat(OncologyReference.topography("C50").valid()).isTrue();
        assertThat(OncologyReference.topography("C81").valid()).isFalse();
        assertThat(OncologyReference.topography("C5").valid()).isFalse();
        assertThat(OncologyReference.topography("D50.9").valid()).isFalse();
        assertThat(OncologyReference.morphology("8140/3").valid()).isTrue();
        assertThat(OncologyReference.morphology("8140/32").valid()).isTrue();
        assertThat(OncologyReference.morphology("8140/4").valid()).isFalse();
        assertThat(OncologyReference.morphology("814/3").valid()).isFalse();
        assertThat(OncologyReference.morphology("8140-3").valid()).isFalse();
        assertThat(OncologyReference.morphology(null).valid()).isTrue();
    }
}
