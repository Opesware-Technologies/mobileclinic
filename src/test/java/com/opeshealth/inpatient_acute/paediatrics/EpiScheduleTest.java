package com.opeshealth.inpatient_acute.paediatrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.inpatient_acute.domain.paediatrics.EpiSchedule;
import com.opeshealth.inpatient_acute.domain.paediatrics.EpiSchedule.*;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Due / overdue arithmetic over a SYNTHETIC schedule (vaccine "VAX": not a real schedule). */
class EpiScheduleTest {
    private static final LocalDate DOB = LocalDate.of(2026, 1, 1);
    private static final List<Dose> SCHEDULE = List.of(new Dose("VAX", 1, "VAX dose 1", 0, 10, 30, null), new Dose("VAX", 2, "VAX dose 2", 20, 40, null, 28));

    private static Status status(LocalDate asOf, List<Given> given, int index) {
        return EpiSchedule.assess(SCHEDULE, DOB, asOf, given).get(index).status();
    }

    @Test
    void upcomingThenDueThenOverdue() {
        assertThat(status(DOB.plusDays(9), List.of(), 0)).isEqualTo(Status.UPCOMING);
        assertThat(status(DOB.plusDays(10), List.of(), 0)).isEqualTo(Status.DUE);
        assertThat(status(DOB.plusDays(30), List.of(), 0)).isEqualTo(Status.DUE);
        assertThat(status(DOB.plusDays(31), List.of(), 0)).isEqualTo(Status.OVERDUE);
    }

    @Test
    void aDoseWithoutOverdueAgeIsNeverOverdue() {
        assertThat(status(DOB.plusDays(5000), List.of(), 1)).isEqualTo(Status.DUE);
    }

    @Test
    void givenDoseIsGivenAndTheMinimumIntervalDelaysTheNext() {
        List<Given> given = List.of(new Given("VAX", 1, DOB.plusDays(35)));
        var r = EpiSchedule.assess(SCHEDULE, DOB, DOB.plusDays(40), given);
        assertThat(r.get(0).status()).isEqualTo(Status.GIVEN);
        assertThat(r.get(1).dueOn()).isEqualTo(DOB.plusDays(63));                      // 35 + 28 days beats the due age 40
        assertThat(r.get(1).status()).isEqualTo(Status.UPCOMING);
        assertThat(status(DOB.plusDays(63), given, 1)).isEqualTo(Status.DUE);
    }

    @Test
    void validatesTheImportedDoseList() {
        assertThat(EpiSchedule.validate(SCHEDULE)).isNull();
        assertThat(EpiSchedule.validate(List.of())).contains("at least 1");
        assertThat(EpiSchedule.validate(List.of(new Dose("VAX", 1, "a", 5, 4, null, null)))).contains("minAgeDays");
        assertThat(EpiSchedule.validate(List.of(new Dose("VAX", 1, "a", 0, 4, 3, null)))).contains("overdueAfterDays");
        assertThat(EpiSchedule.validate(List.of(new Dose("VAX", 1, "a", 0, 4, null, null), new Dose("VAX", 1, "b", 0, 4, null, null)))).contains("twice");
        assertThatThrownBy(() -> EpiSchedule.assess(SCHEDULE, DOB, DOB.minusDays(1), List.of())).isInstanceOf(IllegalArgumentException.class);
    }
}
