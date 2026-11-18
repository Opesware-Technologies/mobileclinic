package com.opeshealth.diagnostics;

import static com.opeshealth.diagnostics.domain.BloodCompatibility.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The full 4x4 AABB tables for red cells and plasma, written out explicitly, plus the decision outcomes. */
class BloodCompatibilityTest {
    // rows: recipient O,A,B,AB ; columns: donor O,A,B,AB
    private static final boolean[][] RED = {{true, false, false, false}, {true, true, false, false}, {true, false, true, false}, {true, true, true, true}};
    private static final boolean[][] PLASMA = {{true, true, true, true}, {false, true, false, true}, {false, false, true, true}, {false, false, false, true}};

    @Test void fullAboTables() {
        for (Abo r : Abo.values()) for (Abo d : Abo.values()) {
            assertThat(aboCompatible(Component.RED_CELLS, r, d)).as("RBC recipient %s donor %s", r, d).isEqualTo(RED[r.ordinal()][d.ordinal()]);
            assertThat(aboCompatible(Component.PLASMA, r, d)).as("plasma recipient %s donor %s", r, d).isEqualTo(PLASMA[r.ordinal()][d.ordinal()]);
        }
        assertThat(acceptableDonorGroups(Component.RED_CELLS, Abo.AB)).containsExactlyInAnyOrder(Abo.O, Abo.A, Abo.B, Abo.AB);
    }

    @Test void decisions() {
        var ok = evaluate(Component.RED_CELLS, Abo.A, Rh.POSITIVE, Abo.O, Rh.NEGATIVE, AntibodyScreen.NEGATIVE, true);
        assertThat(ok.decision()).isEqualTo(Decision.ABO_RH_COMPATIBLE);
        assertThat(ok.review()).contains("Clinician review required");
        assertThat(evaluate(Component.RED_CELLS, Abo.A, Rh.POSITIVE, Abo.B, Rh.POSITIVE, AntibodyScreen.NEGATIVE, true).decision()).isEqualTo(Decision.ABO_INCOMPATIBLE_DO_NOT_ISSUE);
        assertThat(evaluate(Component.RED_CELLS, Abo.O, Rh.NEGATIVE, Abo.O, Rh.POSITIVE, AntibodyScreen.NEGATIVE, true).decision()).isEqualTo(Decision.RH_D_MISMATCH_MEDICAL_DIRECTOR_DECISION);
        assertThat(evaluate(Component.RED_CELLS, Abo.O, Rh.POSITIVE, Abo.O, Rh.NEGATIVE, AntibodyScreen.POSITIVE, true).decision()).isEqualTo(Decision.ANTIBODY_WORKUP_REQUIRED);
        assertThat(evaluate(Component.RED_CELLS, Abo.O, Rh.POSITIVE, Abo.O, Rh.NEGATIVE, AntibodyScreen.NOT_DONE, true).decision()).isEqualTo(Decision.ANTIBODY_WORKUP_REQUIRED);
        assertThat(evaluate(Component.RED_CELLS, Abo.O, Rh.POSITIVE, null, Rh.NEGATIVE, AntibodyScreen.NEGATIVE, true).decision()).isEqualTo(Decision.INSUFFICIENT_DATA);
        // plasma ignores Rh and the antibody screen
        var p = evaluate(Component.PLASMA, Abo.AB, Rh.NEGATIVE, Abo.AB, Rh.POSITIVE, AntibodyScreen.POSITIVE, false);
        assertThat(p.decision()).isEqualTo(Decision.ABO_RH_COMPATIBLE);
        assertThat(p.rhDMismatch()).isFalse();
        assertThat(evaluate(Component.PLASMA, Abo.A, Rh.POSITIVE, Abo.O, Rh.POSITIVE, AntibodyScreen.NEGATIVE, true).decision()).isEqualTo(Decision.ABO_INCOMPATIBLE_DO_NOT_ISSUE);
        // unconfirmed recipient group is reported
        assertThat(evaluate(Component.RED_CELLS, Abo.A, Rh.POSITIVE, Abo.A, Rh.POSITIVE, AntibodyScreen.NEGATIVE, false).reasons()).anyMatch(s -> s.contains("two determinations"));
        assertThat(List.of(Decision.values())).hasSize(5);
    }
}
