package com.opeshealth.governance.domain.longtermcare;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Module 96 Long-Term Care Resident Plan (verification required, from memory: US 42 CFR 483.20 (resident assessment and comprehensive care plan, reviewed periodically) and WHO Integrated care for older people (ICOPE) 2019). admitted -> care_planned (typed next review date) -> reviewed repeatedly -> discharged.
 * Typed field definitions and the state flow are data here, so the service has no clinical rule beyond what the clinic types in.
 */
public final class LongTermCare {
    private LongTermCare() {}

    public enum Status { ADMITTED, CARE_PLANNED, DISCHARGED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    /** One typed input field. */
    public record F(String name, String type, boolean required, int max, List<String> values) {}

    /** One transition: allowed source states, target state, roles that may perform it, the fields it takes. */
    public record Transition(String name, List<Status> from, Status to, java.util.Set<String> roles, List<F> fields) {}

    public static final List<F> CREATE_FIELDS = List.of(new F("admissionSummary", "text", true, 2000, java.util.List.of()));
    public static final List<Transition> TRANSITIONS = List.of(
            new Transition("carePlan", List.of(Status.ADMITTED), Status.CARE_PLANNED, java.util.Set.of("admin", "clinician"), List.of(new F("carePlan", "text", true, 4000, java.util.List.of()), new F("nextReviewDate", "date", true, 10, java.util.List.of()))),
            new Transition("review", List.of(Status.CARE_PLANNED), Status.CARE_PLANNED, java.util.Set.of("admin", "clinician"), List.of(new F("reviewNote", "text", true, 4000, java.util.List.of()), new F("nextReviewDate", "date", true, 10, java.util.List.of()))),
            new Transition("discharge", List.of(Status.ADMITTED, Status.CARE_PLANNED), Status.DISCHARGED, java.util.Set.of("admin", "clinician"), List.of(new F("dischargeNote", "text", true, 2000, java.util.List.of()))));

    /** All value keys of a record, in storage order: the create fields, the transition fields, then {@code <transition>By}/{@code <transition>At}. */
    public static final List<String> KEYS = List.of("admissionSummary", "carePlan", "nextReviewDate", "reviewNote", "dischargeNote", "carePlanBy", "carePlanAt", "reviewBy", "reviewAt", "dischargeBy", "dischargeAt");

    public record Rec(String id, String facilityId, String patientId, Map<String, String> v, Status status, String createdBy, Instant createdAt, Instant updatedAt, long version) {
        public Rec with(Map<String, String> more, Status next, Instant now) {
            Map<String, String> m = new LinkedHashMap<>(v);
            more.forEach((k, x) -> { if (x != null) m.put(k, x); });
            return new Rec(id, facilityId, patientId, m, next, createdBy, createdAt, now, version);
        }
    }
}
