package com.opeshealth.governance.domain.vigilance;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Module 99 Adverse Drug Reaction Reports (verification required, from memory: WHO-UMC causality assessment system; ICH E2A (1994) seriousness criteria; ICH E2B(R3) individual case safety report). reported -> assessed (WHO-UMC category chosen by the assessor) -> submitted to the regulator (reference) -> closed.
 * Typed field definitions and the state flow are data here, so the service has no clinical rule beyond what the clinic types in.
 */
public final class Vigilance {
    private Vigilance() {}

    public enum Status { REPORTED, ASSESSED, SUBMITTED, CLOSED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    /** One typed input field. */
    public record F(String name, String type, boolean required, int max, List<String> values) {}

    /** One transition: allowed source states, target state, roles that may perform it, the fields it takes. */
    public record Transition(String name, List<Status> from, Status to, java.util.Set<String> roles, List<F> fields) {}

    public static final List<F> CREATE_FIELDS = List.of(new F("suspectProduct", "text", true, 200, java.util.List.of()), new F("reactionDescription", "text", true, 2000, java.util.List.of()), new F("onsetDate", "date", true, 10, java.util.List.of()), new F("serious", "bool", true, 5, java.util.List.of()), new F("seriousnessCriterion", "enum", false, 40, java.util.List.of("death", "life_threatening", "hospitalisation", "disability", "congenital_anomaly", "other_medically_important")));
    public static final List<Transition> TRANSITIONS = List.of(
            new Transition("causalityAssessment", List.of(Status.REPORTED), Status.ASSESSED, java.util.Set.of("admin", "clinician", "pharmacist"), List.of(new F("causality", "enum", true, 40, java.util.List.of("certain", "probable", "possible", "unlikely", "conditional", "unassessable")), new F("rationale", "text", true, 2000, java.util.List.of()))),
            new Transition("regulatorSubmission", List.of(Status.ASSESSED), Status.SUBMITTED, java.util.Set.of("admin", "pharmacist"), List.of(new F("regulatorRef", "text", true, 120, java.util.List.of()), new F("submittedOn", "date", true, 10, java.util.List.of()))),
            new Transition("closure", List.of(Status.ASSESSED, Status.SUBMITTED), Status.CLOSED, java.util.Set.of("admin", "pharmacist"), List.of(new F("outcome", "text", true, 2000, java.util.List.of()))));

    /** All value keys of a record, in storage order: the create fields, the transition fields, then {@code <transition>By}/{@code <transition>At}. */
    public static final List<String> KEYS = List.of("suspectProduct", "reactionDescription", "onsetDate", "serious", "seriousnessCriterion", "causality", "rationale", "regulatorRef", "submittedOn", "outcome", "causalityAssessmentBy", "causalityAssessmentAt", "regulatorSubmissionBy", "regulatorSubmissionAt", "closureBy", "closureAt");

    public record Rec(String id, String facilityId, String patientId, Map<String, String> v, Status status, String createdBy, Instant createdAt, Instant updatedAt, long version) {
        public Rec with(Map<String, String> more, Status next, Instant now) {
            Map<String, String> m = new LinkedHashMap<>(v);
            more.forEach((k, x) -> { if (x != null) m.put(k, x); });
            return new Rec(id, facilityId, patientId, m, next, createdBy, createdAt, now, version);
        }
    }
}
