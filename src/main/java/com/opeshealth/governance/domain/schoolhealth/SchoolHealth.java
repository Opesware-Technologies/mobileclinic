package com.opeshealth.governance.domain.schoolhealth;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Module 97 School Health Screening and Parent Notification (verification required, from memory: WHO and UNESCO Global standards for health-promoting schools (2021)). screened -> assessed -> parent notified (date and method) -> referred or closed.
 * Typed field definitions and the state flow are data here, so the service has no clinical rule beyond what the clinic types in.
 */
public final class SchoolHealth {
    private SchoolHealth() {}

    public enum Status { SCREENED, ASSESSED, NOTIFIED, REFERRED, CLOSED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    /** One typed input field. */
    public record F(String name, String type, boolean required, int max, List<String> values) {}

    /** One transition: allowed source states, target state, roles that may perform it, the fields it takes. */
    public record Transition(String name, List<Status> from, Status to, java.util.Set<String> roles, List<F> fields) {}

    public static final List<F> CREATE_FIELDS = List.of(new F("schoolRef", "text", true, 120, java.util.List.of()), new F("screeningReason", "text", true, 1000, java.util.List.of()));
    public static final List<Transition> TRANSITIONS = List.of(
            new Transition("assessment", List.of(Status.SCREENED), Status.ASSESSED, java.util.Set.of("admin", "clinician"), List.of(new F("findings", "text", true, 4000, java.util.List.of()), new F("referralNeeded", "bool", true, 5, java.util.List.of()))),
            new Transition("parentNotification", List.of(Status.ASSESSED), Status.NOTIFIED, java.util.Set.of("admin", "clinician", "triage_nurse"), List.of(new F("notifiedOn", "date", true, 10, java.util.List.of()), new F("notificationMethod", "enum", true, 40, java.util.List.of("phone", "letter", "in_person", "sms")), new F("consentRef", "text", false, 120, java.util.List.of()))),
            new Transition("referral", List.of(Status.NOTIFIED), Status.REFERRED, java.util.Set.of("admin", "clinician"), List.of(new F("referredTo", "text", true, 200, java.util.List.of()))),
            new Transition("closure", List.of(Status.ASSESSED, Status.NOTIFIED, Status.REFERRED), Status.CLOSED, java.util.Set.of("admin", "clinician"), List.of(new F("outcome", "text", true, 2000, java.util.List.of()))));

    /** All value keys of a record, in storage order: the create fields, the transition fields, then {@code <transition>By}/{@code <transition>At}. */
    public static final List<String> KEYS = List.of("schoolRef", "screeningReason", "findings", "referralNeeded", "notifiedOn", "notificationMethod", "consentRef", "referredTo", "outcome", "assessmentBy", "assessmentAt", "parentNotificationBy", "parentNotificationAt", "referralBy", "referralAt", "closureBy", "closureAt");

    public record Rec(String id, String facilityId, String patientId, Map<String, String> v, Status status, String createdBy, Instant createdAt, Instant updatedAt, long version) {
        public Rec with(Map<String, String> more, Status next, Instant now) {
            Map<String, String> m = new LinkedHashMap<>(v);
            more.forEach((k, x) -> { if (x != null) m.put(k, x); });
            return new Rec(id, facilityId, patientId, m, next, createdBy, createdAt, now, version);
        }
    }
}
