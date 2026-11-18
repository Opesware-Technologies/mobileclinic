package com.opeshealth.inpatient_acute.paediatrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.inpatient_acute.domain.paediatrics.Lms;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The LMS arithmetic over SYNTHETIC rows (not a WHO table): identities of the method, interpolation, bounds and table validation. */
class LmsTest {
    private static final List<Lms.Row> ROWS = List.of(new Lms.Row(0, 1, 10, 0.1), new Lms.Row(10, 1, 20, 0.2), new Lms.Row(20, 0, 30, 0.1));

    @Test
    void lOneIsALinearZScore() {
        // L=1: z = (y/M - 1)/S = (11/10 - 1)/0.1 = 1
        assertThat(Lms.z(Lms.at(ROWS, 0), 11, false)).isEqualTo(1.0, org.assertj.core.data.Offset.offset(1e-12));
    }

    @Test
    void lZeroUsesTheLogarithm() {
        // L=0: z = ln(y/M)/S
        assertThat(Lms.z(Lms.at(ROWS, 20), 30 * Math.exp(0.1 * 2), false)).isEqualTo(2.0, org.assertj.core.data.Offset.offset(1e-12));
    }

    @Test
    void medianIsZeroAndInterpolationIsLinear() {
        Lms.Point p = Lms.at(ROWS, 5);
        assertThat(p.interpolated()).isTrue();
        assertThat(p.m()).isEqualTo(15.0);
        assertThat(p.s()).isEqualTo(0.15, org.assertj.core.data.Offset.offset(1e-12));
        assertThat(Lms.z(p, 15, false)).isZero();
        assertThat(Lms.at(ROWS, 10).interpolated()).isFalse();
    }

    @Test
    void refusesAgesOutsideTheImportedTableAndNonPositiveValues() {
        assertThatThrownBy(() -> Lms.at(ROWS, 21)).isInstanceOf(Lms.OutOfRange.class);
        assertThatThrownBy(() -> Lms.at(ROWS, -1)).isInstanceOf(Lms.OutOfRange.class);
        assertThatThrownBy(() -> Lms.z(Lms.at(ROWS, 0), 0, false)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void tailAdjustmentOnlyActsBeyondThreeSd() {
        Lms.Point p = Lms.at(ROWS, 0);
        double inside = 10 * Math.pow(1 + 1 * 0.1 * 2.5, 1.0);                       // +2.5 SD with L=1: unchanged by the adjustment
        assertThat(Lms.z(p, inside, true)).isEqualTo(Lms.z(p, inside, false));
        double sd2 = Lms.sd(p, 2), sd3 = Lms.sd(p, 3), y = sd3 + (sd3 - sd2);          // one SD-step beyond +3: restricted z is exactly 4
        assertThat(Lms.z(p, y, true)).isEqualTo(4.0, org.assertj.core.data.Offset.offset(1e-12));
        assertThat(Lms.z(p, Lms.sd(p, -3) - (Lms.sd(p, -2) - Lms.sd(p, -3)), true)).isEqualTo(-4.0, org.assertj.core.data.Offset.offset(1e-12));
    }

    @Test
    void validateRejectsBadTables() {
        assertThat(Lms.validate(ROWS)).isNull();
        assertThat(Lms.validate(List.of(new Lms.Row(0, 1, 10, 0.1)))).contains("at least 2");
        assertThat(Lms.validate(List.of(new Lms.Row(0, 1, 10, 0.1), new Lms.Row(0, 1, 10, 0.1)))).contains("strictly increasing");
        assertThat(Lms.validate(List.of(new Lms.Row(0, 1, 0, 0.1), new Lms.Row(1, 1, 10, 0.1)))).contains("M must be positive");
        assertThat(Lms.validate(List.of(new Lms.Row(0, 1, 10, 0), new Lms.Row(1, 1, 10, 0.1)))).contains("S must be positive");
        assertThat(Lms.validate(List.of(new Lms.Row(0, Double.NaN, 10, 0.1), new Lms.Row(1, 1, 10, 0.1)))).contains("finite");
    }
}
