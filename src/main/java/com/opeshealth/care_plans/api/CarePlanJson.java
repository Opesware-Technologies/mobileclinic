package com.opeshealth.care_plans.api;

import com.opeshealth.care_plans.application.CarePlanException;
import com.opeshealth.care_plans.application.CarePlanException.Kind;
import com.opeshealth.care_plans.domain.CarePlans;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Request bodies arrive as raw text and are parsed only AFTER the role check (role before body). */
final class CarePlanJson {
    private CarePlanJson() {}
    private static final JsonMapper JSON = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

    static <T> T body(String raw, Class<T> type) {
        if (raw == null || raw.isBlank()) throw new CarePlanException(Kind.INVALID, "request body is required");
        try {
            return JSON.readValue(raw, type);
        } catch (RuntimeException e) {
            Throwable c = e;
            while (c.getCause() != null && c.getCause() != c) c = c.getCause();
            if (c instanceof CarePlans.Invalid || c instanceof CarePlanException) throw new CarePlanException(Kind.INVALID, c.getMessage());
            throw new CarePlanException(Kind.INVALID, "request body is not valid JSON for this operation");
        }
    }

    static Long ifMatch(String h) {
        if (h == null || h.isBlank()) return null;
        String v = h.strip();
        if (v.startsWith("W/")) v = v.substring(2);
        try { return Long.parseLong(v.replace("\"", "")); } catch (NumberFormatException e) { return -1L; }
    }

    static LocalDate date(String s, String name) {
        if (s == null || s.isBlank()) return null;
        try { return LocalDate.parse(s.trim()); } catch (RuntimeException e) { throw new CarePlanException(Kind.INVALID, name + " must be yyyy-mm-dd"); }
    }

    static java.time.Instant instant(String s, String name) {
        if (s == null || s.isBlank()) return null;
        try { return java.time.Instant.parse(s.trim()); } catch (RuntimeException e) { throw new CarePlanException(Kind.INVALID, name + " must be an ISO-8601 instant"); }
    }

    public record Cadence(String kind, Integer value) {}
    public record DefinitionBody(Cadence cadence, Integer durationMonths, Boolean monthlyReview, Integer refillEveryDays, Boolean allowPatientChat, List<CarePlans.Education> education) {
        CarePlans.Definition toDomain() {
            if (cadence == null) throw new CarePlanException(Kind.INVALID, "definition.cadence is required");
            try {
                return new CarePlans.Definition(cadence.kind(), cadence.value() == null ? 0 : cadence.value(), durationMonths, Boolean.TRUE.equals(monthlyReview), refillEveryDays,
                        Boolean.TRUE.equals(allowPatientChat), education);
            } catch (CarePlans.Invalid e) { throw new CarePlanException(Kind.INVALID, e.getMessage()); }
        }
    }
    public record DayRuleBody(String weekday, Integer monthDay, String time, String timeZone) {
        CarePlans.DayRule toDomain() {
            try {
                return new CarePlans.DayRule(weekday == null ? null : DayOfWeek.valueOf(weekday.trim().toUpperCase()), monthDay, time == null ? null : LocalTime.parse(time.trim()), timeZone);
            } catch (CarePlans.Invalid e) { throw new CarePlanException(Kind.INVALID, e.getMessage()); }
            catch (RuntimeException e) { throw new CarePlanException(Kind.INVALID, "dayRule: weekday MONDAY..SUNDAY, time HH:mm, timeZone IANA"); }
        }
    }
    static CarePlans.DayRule rule(DayRuleBody b) { return b == null ? null : b.toDomain(); }
}
