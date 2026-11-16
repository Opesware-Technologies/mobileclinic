package com.opeshealth.governance.domain.masterdata;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Module 83 Master Data Items (verification required, from memory: ISO 8000-110:2021 (master data quality, exchange of characteristic data) and DAMA-DMBOK 2 (data stewardship)). draft -> approved by a steward -> retired with a reason; (domain, code) is unique per tenant.
 * Typed field definitions and the state flow are data here, so the service has no clinical rule beyond what the clinic types in.
 */
public final class MasterData {
    private MasterData() {}

    public enum Status { DRAFT, APPROVED, RETIRED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    /** One typed input field. */
    public record F(String name, String type, boolean required, int max, List<String> values) {}

    /** One transition: allowed source states, target state, roles that may perform it, the fields it takes. */
    public record Transition(String name, List<Status> from, Status to, java.util.Set<String> roles, List<F> fields) {}

    public static final List<F> CREATE_FIELDS = List.of(new F("domain", "text", true, 40, java.util.List.of()), new F("code", "text", true, 60, java.util.List.of()), new F("nameEn", "text", true, 200, java.util.List.of()), new F("nameFr", "text", true, 200, java.util.List.of()));
    public static final List<Transition> TRANSITIONS = List.of(
            new Transition("approval", List.of(Status.DRAFT), Status.APPROVED, java.util.Set.of("admin"), List.of(new F("approvalNote", "text", false, 500, java.util.List.of()))),
            new Transition("retirement", List.of(Status.APPROVED), Status.RETIRED, java.util.Set.of("admin"), List.of(new F("retirementReason", "text", true, 500, java.util.List.of()))));

    /** All value keys of a record, in storage order: the create fields, the transition fields, then {@code <transition>By}/{@code <transition>At}. */
    public static final List<String> KEYS = List.of("domain", "code", "nameEn", "nameFr", "approvalNote", "retirementReason", "approvalBy", "approvalAt", "retirementBy", "retirementAt");

    public record Rec(String id, Map<String, String> v, Status status, String createdBy, Instant createdAt, Instant updatedAt, long version) {
        public Rec with(Map<String, String> more, Status next, Instant now) {
            Map<String, String> m = new LinkedHashMap<>(v);
            more.forEach((k, x) -> { if (x != null) m.put(k, x); });
            return new Rec(id, m, next, createdBy, createdAt, now, version);
        }
    }
}
