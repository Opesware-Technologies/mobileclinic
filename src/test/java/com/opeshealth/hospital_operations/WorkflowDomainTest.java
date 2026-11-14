package com.opeshealth.hospital_operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.hospital_operations.domain.Workflow;
import com.opeshealth.hospital_operations.domain.Workflow.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Pure rules of the care workflow: the bed-day night rule (D374) and the worklist item invariants. */
class WorkflowDomainTest {
    private static final LocalDate D = LocalDate.of(2031, 3, 10);

    @Test
    void anAdmittedPatientIsChargedOnlyForNightsThatHavePassed() {
        assertThat(Workflow.nightsDue(D, null, D, D, 62)).isEmpty();                              // admitted today: no night slept yet
        assertThat(Workflow.nightsDue(D, null, D, D.plusDays(1), 62)).containsExactly(D);
        assertThat(Workflow.nightsDue(D, null, D, D.plusDays(3), 62)).containsExactly(D, D.plusDays(1), D.plusDays(2));
    }

    @Test
    void onlyUnchargedNightsAreDueAndTheRunIsBounded() {
        assertThat(Workflow.nightsDue(D, null, D.plusDays(2), D.plusDays(4), 62)).containsExactly(D.plusDays(2), D.plusDays(3));
        assertThat(Workflow.nightsDue(D, null, D.plusDays(4), D.plusDays(4), 62)).isEmpty();      // all charged: nothing, so a re-run never double-charges
        assertThat(Workflow.nightsDue(D, null, D, D.plusDays(100), 5)).hasSize(5).first().isEqualTo(D);
    }

    @Test
    void aStayThatEndsTheDayItBeganCountsOneNightLikeTheTypeScriptMinimumOfOneDay() {
        assertThat(Workflow.nightsDue(D, D, D, D, 62)).containsExactly(D);                         // TypeScript: days = max(1, entered days)
        assertThat(Workflow.nightsDue(D, D.plusDays(3), D, D.plusDays(10), 62)).containsExactly(D, D.plusDays(1), D.plusDays(2));   // the discharge day itself is not a night
        assertThat(Workflow.nightsDue(D, D.plusDays(3), D.plusDays(3), D.plusDays(10), 62)).isEmpty();
    }

    @Test
    void nextNightBeforeAdmissionNeverChargesBeforeTheAdmissionDate() {
        assertThat(Workflow.nightsDue(D, null, D.minusDays(5), D.plusDays(1), 62)).containsExactly(D);
    }

    @Test
    void workItemInvariants() {
        Instant t = Instant.parse("2031-03-10T10:00:00Z");
        WorkItem it = new WorkItem("i1", "f", Queue.PHARMACY, "rx:e:0", "p1", "Name", "encounter", "e", "Dispense 2 x X", Priority.ROUTINE, 2, Map.of("medicationId", "m"), Status.OPEN, t, t, null, null, 1);
        WorkItem done = it.completed(t.plusSeconds(5), "u");
        assertThat(done.status()).isEqualTo(Status.DONE);
        assertThat(done.completedAt()).isEqualTo(t.plusSeconds(5));
        assertThatThrownBy(() -> done.completed(t, "u")).isInstanceOf(WorkflowValidationException.class);   // a done item cannot be completed (and so never reopened/doubled)
        assertThatThrownBy(() -> new WorkItem("i", "f", Queue.LAB, "", "p", "", "r", "x", "t", null, null, null, null, t, t, null, null, 1)).isInstanceOf(WorkflowValidationException.class);   // dedupe key required
        assertThatThrownBy(() -> new WorkItem("i", "f", Queue.PHARMACY, "k", "p", "", "r", "x", "t", null, 0, null, null, t, t, null, null, 1)).isInstanceOf(WorkflowValidationException.class);
    }

    @Test
    void queuesAreTheClinicsRealDesks() {
        assertThat(List.of(Queue.values()).stream().map(Queue::db)).containsExactly("triage", "doctor", "pharmacy", "lab", "imaging", "admission", "cashier");
    }
}
