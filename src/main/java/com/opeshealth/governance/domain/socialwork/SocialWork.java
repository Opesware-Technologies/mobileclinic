package com.opeshealth.governance.domain.socialwork;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Module 80 Social Work Case Flow (verification required, from memory: NASW Standards for Social Work Practice in Health Care Settings (2016)). referral -> assessed -> planned (typed review date) -> closed with an outcome.
 * Typed field definitions and the state flow are data here, so the service has no clinical rule beyond what the clinic types in.
 */
public final class SocialWork {
    private SocialWork() {}

    public enum Status { REFERRED, ASSESSED, PLANNED, CLOSED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    /** One typed input field. */
    public record F(String name, String type, boolean required, int max, List<String> values) {}

    /** One transition: allowed source states, target state, roles that may perform it, the fields it takes. */
    public record Transition(String name, List<Status> from, Status to, java.util.Set<String> roles, List<F> fields) {}

    public static final List<F> CREATE_FIELDS = List.of(new F("referralReason", "text", true, 2000, java.util.List.of()), new F("urgency", "enum", true, 40, java.util.List.of("routine", "urgent")));
    public static final List<Transition> TRANSITIONS = List.of(
            new Transition("assessment", List.of(Status.REFERRED), Status.ASSESSED, java.util.Set.of("admin", "clinician"), List.of(new F("assessmentSummary", "text", true, 4000, java.util.List.of()), new F("needs", "text", false, 2000, java.util.List.of()))),
            new Transition("plan", List.of(Status.ASSESSED), Status.PLANNED, java.util.Set.of("admin", "clinician"), List.of(new F("goals", "text", true, 4000, java.util.List.of()), new F("planReviewDate", "date", true, 10, java.util.List.of()))),
            new Transition("closure", List.of(Status.ASSESSED, Status.PLANNED), Status.CLOSED, java.util.Set.of("admin", "clinician"), List.of(new F("outcome", "text", true, 2000, java.util.List.of()))));

    /** All value keys of a record, in storage order: the create fields, the transition fields, then {@code <transition>By}/{@code <transition>At}. */
    public static final List<String> KEYS = List.of("referralReason", "urgency", "assessmentSummary", "needs", "goals", "planReviewDate", "outcome", "assessmentBy", "assessmentAt", "planBy", "planAt", "closureBy", "closureAt");

    public record Rec(String id, String facilityId, String patientId, Map<String, String> v, Status status, String createdBy, Instant createdAt, Instant updatedAt, long version) {
        public Rec with(Map<String, String> more, Status next, Instant now) {
            Map<String, String> m = new LinkedHashMap<>(v);
            more.forEach((k, x) -> { if (x != null) m.put(k, x); });
            return new Rec(id, facilityId, patientId, m, next, createdBy, createdAt, now, version);
        }
    }
}
