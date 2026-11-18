package com.opeshealth.governance.domain.correctionalhealth;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Module 98 Correctional Sick-Call Requests (verification required, from memory: UN Standard Minimum Rules for the Treatment of Prisoners (Mandela Rules, 2015) rules 24-35 and NCCHC Standards for Health Services in Jails (2018)). received -> triaged by a clinician (urgency and optional follow-up date) -> seen -> closed.
 * Typed field definitions and the state flow are data here, so the service has no clinical rule beyond what the clinic types in.
 */
public final class CorrectionalHealth {
    private CorrectionalHealth() {}

    public enum Status { RECEIVED, TRIAGED, SEEN, CLOSED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    /** One typed input field. */
    public record F(String name, String type, boolean required, int max, List<String> values) {}

    /** One transition: allowed source states, target state, roles that may perform it, the fields it takes. */
    public record Transition(String name, List<Status> from, Status to, java.util.Set<String> roles, List<F> fields) {}

    public static final List<F> CREATE_FIELDS = List.of(new F("complaint", "text", true, 2000, java.util.List.of()));
    public static final List<Transition> TRANSITIONS = List.of(
            new Transition("triage", List.of(Status.RECEIVED), Status.TRIAGED, java.util.Set.of("admin", "clinician", "triage_nurse"), List.of(new F("urgency", "enum", true, 40, java.util.List.of("routine", "urgent", "emergency")), new F("triageNote", "text", true, 2000, java.util.List.of()), new F("followUpBy", "date", false, 10, java.util.List.of()))),
            new Transition("consultation", List.of(Status.TRIAGED), Status.SEEN, java.util.Set.of("admin", "clinician"), List.of(new F("clinicalNote", "text", true, 4000, java.util.List.of()))),
            new Transition("closure", List.of(Status.SEEN), Status.CLOSED, java.util.Set.of("admin", "clinician"), List.of(new F("outcome", "text", true, 2000, java.util.List.of()))));

    /** All value keys of a record, in storage order: the create fields, the transition fields, then {@code <transition>By}/{@code <transition>At}. */
    public static final List<String> KEYS = List.of("complaint", "urgency", "triageNote", "followUpBy", "clinicalNote", "outcome", "triageBy", "triageAt", "consultationBy", "consultationAt", "closureBy", "closureAt");

    public record Rec(String id, String facilityId, String patientId, Map<String, String> v, Status status, String createdBy, Instant createdAt, Instant updatedAt, long version) {
        public Rec with(Map<String, String> more, Status next, Instant now) {
            Map<String, String> m = new LinkedHashMap<>(v);
            more.forEach((k, x) -> { if (x != null) m.put(k, x); });
            return new Rec(id, facilityId, patientId, m, next, createdBy, createdAt, now, version);
        }
    }
}
