package com.opeshealth.care_plans.domain;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Care plans: pure model and rules (no Spring, no JDBC). No clinical number lives here: cadence, checks, targets, grace periods and escalation steps are tenant /
 * facility configuration. A check's target is shown only when the template version is verified by a clinician (D3); until then every check is
 * "verification required".
 */
public final class CarePlans {
    private CarePlans() {}

    public static final class Invalid extends RuntimeException { public Invalid(String m) { super(m); } }

    public static final Set<String> CONDITIONS = Set.of("diabetes", "hypertension", "hiv", "antenatal", "asthma", "ckd", "tb", "other");
    public static final Set<String> VISIBILITY = Set.of("staff_only", "patient_subscribable");
    public static final Set<String> CADENCE = Set.of("weekly", "every_n_days", "monthly_day");
    public static final Set<String> CHECK_KINDS = Set.of("numeric", "coded", "boolean", "free_text");
    public static final Set<String> CHECK_SOURCES = Set.of("vitals", "lab", "manual");
    public static final Set<String> ESCALATION_ACTIONS = Set.of("notify_clinician", "create_follow_up", "notify_supervisor");
    public static final Set<String> REGISTRY_KINDS = Set.of("ncd", "hiv", "pregnancy", "tb");
    public static final Set<String> BILLING_PERIODS = Set.of("monthly", "quarterly", "programme");

    public record Education(String titleEn, String titleFr, String bodyEn, String bodyFr) {}
    /** cadence: weekly (value = every N weeks), every_n_days (value = N days), monthly_day (value unused; the day comes from the enrolment's day rule). */
    public record Definition(String cadenceKind, int cadenceValue, Integer durationMonths, boolean monthlyReview, Integer refillEveryDays, boolean allowPatientChat, List<Education> education) {
        public Definition {
            if (cadenceKind == null || !CADENCE.contains(cadenceKind)) throw new Invalid("cadence.kind must be weekly, every_n_days or monthly_day");
            if (cadenceKind.equals("weekly") && (cadenceValue < 1 || cadenceValue > 52)) throw new Invalid("cadence.value (weeks) must be between 1 and 52");
            if (cadenceKind.equals("every_n_days") && (cadenceValue < 1 || cadenceValue > 366)) throw new Invalid("cadence.value (days) must be between 1 and 366");
            if (cadenceKind.equals("monthly_day")) cadenceValue = 1;
            if (durationMonths != null && (durationMonths < 1 || durationMonths > 600)) throw new Invalid("durationMonths must be between 1 and 600");
            if (refillEveryDays != null && (refillEveryDays < 1 || refillEveryDays > 366)) throw new Invalid("refillEveryDays must be between 1 and 366");
            education = education == null ? List.of() : List.copyOf(education);
            if (education.size() > 50) throw new Invalid("at most 50 education items");
            for (Education e : education) if (blank(e.titleEn()) || blank(e.titleFr())) throw new Invalid("every education item needs titleEn and titleFr");
        }
    }
    /** targetLow/targetHigh are optional and never seeded; targetNote explains the source the facility used. */
    public record Check(String code, String labelEn, String labelFr, String kind, String unit, String source, BigDecimal targetLow, BigDecimal targetHigh, String targetNote) {
        public Check {
            if (code == null || !code.matches("[a-z0-9_]{1,60}")) throw new Invalid("check code must be 1-60 of a-z, 0-9, _");
            if (blank(labelEn) || blank(labelFr)) throw new Invalid("check " + code + " needs labelEn and labelFr");
            if (kind == null || !CHECK_KINDS.contains(kind)) throw new Invalid("check " + code + " kind must be numeric, coded, boolean or free_text");
            if (source == null || !CHECK_SOURCES.contains(source)) throw new Invalid("check " + code + " source must be vitals, lab or manual");
            if ((targetLow != null || targetHigh != null) && !kind.equals("numeric")) throw new Invalid("check " + code + ": targets apply to numeric checks only");
            if (targetLow != null && targetHigh != null && targetLow.compareTo(targetHigh) > 0) throw new Invalid("check " + code + ": targetLow must not exceed targetHigh");
        }
    }

    public static List<Check> validChecks(List<Check> checks) {
        List<Check> c = checks == null ? List.of() : List.copyOf(checks);
        if (c.size() > 40) throw new Invalid("at most 40 checks");
        Set<String> seen = new HashSet<>();
        for (Check x : c) if (!seen.add(x.code())) throw new Invalid("duplicate check code " + x.code());
        return c;
    }

    public record EscalationStep(int afterDays, String action) {
        public EscalationStep {
            if (afterDays < 0 || afterDays > 90) throw new Invalid("escalation afterDays must be between 0 and 90");
            if (action == null || !ESCALATION_ACTIONS.contains(action)) throw new Invalid("escalation action must be notify_clinician, create_follow_up or notify_supervisor");
        }
    }

    public static List<EscalationStep> validSteps(List<EscalationStep> steps) {
        if (steps == null) return null;
        if (steps.size() > 10) throw new Invalid("at most 10 escalation steps");
        List<EscalationStep> s = new ArrayList<>(steps);
        s.sort(java.util.Comparator.comparingInt(EscalationStep::afterDays));
        return List.copyOf(s);
    }

    /** "Their day": a weekday (weekly / every_n_days anchor) or a day of month (monthly_day, 1-28), a local time and the facility time zone. */
    public record DayRule(DayOfWeek weekday, Integer monthDay, LocalTime time, String timeZone) {
        public DayRule {
            if (time == null) throw new Invalid("dayRule.time is required (HH:mm)");
            if (timeZone == null || timeZone.isBlank()) throw new Invalid("dayRule.timeZone is required (IANA zone of the facility)");
            try { java.time.ZoneId.of(timeZone); } catch (RuntimeException e) { throw new Invalid("dayRule.timeZone is not a valid IANA zone"); }
            if (monthDay != null && (monthDay < 1 || monthDay > 28)) throw new Invalid("dayRule.monthDay must be between 1 and 28");
        }
        public void requireFor(String cadenceKind) {
            if (cadenceKind.equals("monthly_day") && monthDay == null) throw new Invalid("this plan's cadence needs dayRule.monthDay");
            if (!cadenceKind.equals("monthly_day") && weekday == null) throw new Invalid("this plan's cadence needs dayRule.weekday");
        }
        public Instant at(LocalDate d) { return d.atTime(time).atZone(java.time.ZoneId.of(timeZone)).toInstant(); }
    }

    /**
     * The visit dates of a plan from {@code start}, numbered from 1 (seq), up to and including {@code until} and never past {@code end}. Deterministic, so the
     * generator can re-run and insert-if-absent by seq.
     */
    public record PlannedDate(int seq, LocalDate date) {}

    public static List<PlannedDate> plannedDates(Definition def, DayRule rule, LocalDate start, LocalDate until, LocalDate end) {
        rule.requireFor(def.cadenceKind());
        List<PlannedDate> out = new ArrayList<>();
        LocalDate stop = end != null && end.isBefore(until) ? end : until;
        LocalDate d;
        switch (def.cadenceKind()) {
            case "monthly_day" -> {
                LocalDate first = start.withDayOfMonth(rule.monthDay());
                if (first.isBefore(start)) first = first.plusMonths(1);
                d = first;
                for (int seq = 1; !d.isAfter(stop) && seq <= 5000; seq++, d = first.plusMonths(seq - 1)) out.add(new PlannedDate(seq, d));
            }
            default -> {
                d = start;
                while (d.getDayOfWeek() != rule.weekday()) d = d.plusDays(1);
                int step = def.cadenceKind().equals("weekly") ? 7 * def.cadenceValue() : def.cadenceValue();
                for (int seq = 1; !d.isAfter(stop) && seq <= 5000; seq++, d = d.plusDays(step)) out.add(new PlannedDate(seq, d));
            }
        }
        return out;
    }

    // ---- enrolment state machine ----
    public static final Set<String> OPEN = Set.of("pending_acceptance", "pending_payment", "active", "paused");

    /** Staff transitions (pause, resume, withdraw, discharge, complete, decline): the target status, or Invalid. */
    public static String transition(String from, String action) {
        return switch (action == null ? "" : action) {
            case "pause" -> req(from, Set.of("active"), "paused");
            case "resume" -> req(from, Set.of("paused"), "active");
            case "withdraw" -> req(from, OPEN, "withdrawn");
            case "discharge" -> req(from, Set.of("active", "paused"), "discharged");
            case "complete" -> req(from, Set.of("active", "paused"), "completed");
            case "decline" -> req(from, Set.of("pending_acceptance"), "declined");
            default -> throw new Invalid("action must be pause, resume, withdraw, discharge, complete or decline");
        };
    }

    private static String req(String from, Set<String> allowed, String to) {
        if (!allowed.contains(from)) throw new IllegalStateException("not allowed from status " + from);
        return to;
    }

    /** Visit outcome recorded by staff. */
    public static String visitTransition(String from, String action) {
        Set<String> openish = Set.of("planned", "booked", "missed");
        return switch (action == null ? "" : action) {
            case "attended" -> req(from, openish, "attended");
            case "missed" -> req(from, Set.of("planned", "booked"), "missed");
            case "excused" -> req(from, openish, "excused");
            default -> throw new Invalid("action must be attended, missed or excused");
        };
    }

    /** Next period end of a subscription; programme = the plan duration (null = open-ended). */
    public static LocalDate periodEnd(String billingPeriod, LocalDate start, Integer durationMonths) {
        return switch (billingPeriod == null ? "monthly" : billingPeriod) {
            case "quarterly" -> start.plusMonths(3).minusDays(1);
            case "programme" -> durationMonths == null ? null : start.plusMonths(durationMonths).minusDays(1);
            default -> start.plusMonths(1).minusDays(1);
        };
    }

    public static boolean blank(String s) { return s == null || s.isBlank(); }
}
