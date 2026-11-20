package com.opeshealth.workforce.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/** The professional profile of a staff member (feat/staff-id-profile). Validation only; persistence and visibility live in the application layer. */
public final class StaffProfile {
    private StaffProfile() {}

    public static final int ABOUT_MAX = 1000;
    public static final int MAX_ITEMS = 30;

    public static class ProfileValidationException extends RuntimeException {
        public ProfileValidationException(String m) { super(m); }
    }

    public record Education(String degree, String institution, Integer year) {}
    /** from / to are yyyy-MM; to null = current. */
    public record Work(String employer, String role, String from, String to) {}

    public record Profile(String employeeId, LocalDate dateOfBirth, String about, String specialty, String licenseIssuingBody, Integer yearsOfExperience, List<String> languages,
                          List<Education> education, List<Work> workHistory, boolean hasPhoto, long version, Instant updatedAt) {
        public static Profile empty(String employeeId) { return new Profile(employeeId, null, null, null, null, null, List.of(), List.of(), List.of(), false, 0, null); }
    }

    public static String text(String v, String what, int max) {
        if (v == null) return null;
        String s = v.strip();
        if (s.isEmpty()) return null;
        if (s.length() > max) throw new ProfileValidationException(what + " is at most " + max + " characters");
        if (s.chars().anyMatch(c -> c < 0x20 && c != '\n' && c != '\t')) throw new ProfileValidationException(what + " contains control characters");
        return s;
    }

    private static String required(String v, String what, int max) {
        String s = text(v, what, max);
        if (s == null) throw new ProfileValidationException(what + " is required");
        return s;
    }

    public static List<String> languages(List<String> in) {
        if (in == null) return List.of();
        if (in.size() > MAX_ITEMS) throw new ProfileValidationException("at most " + MAX_ITEMS + " languages");
        List<String> out = new ArrayList<>();
        for (String l : in) { String s = required(l, "language", 60); if (!out.contains(s)) out.add(s); }
        return List.copyOf(out);
    }

    public static List<Education> education(List<Education> in, int currentYear) {
        if (in == null) return List.of();
        if (in.size() > MAX_ITEMS) throw new ProfileValidationException("at most " + MAX_ITEMS + " education entries");
        List<Education> out = new ArrayList<>();
        for (Education e : in) {
            if (e == null) throw new ProfileValidationException("education entry is required");
            Integer y = e.year();
            if (y != null && (y < 1900 || y > currentYear + 6)) throw new ProfileValidationException("education year is out of range");
            out.add(new Education(required(e.degree(), "degree", 160), required(e.institution(), "school or institution", 200), y));
        }
        return List.copyOf(out);
    }

    public static List<Work> workHistory(List<Work> in, YearMonth now) {
        if (in == null) return List.of();
        if (in.size() > MAX_ITEMS) throw new ProfileValidationException("at most " + MAX_ITEMS + " work history entries");
        List<Work> out = new ArrayList<>();
        for (Work w : in) {
            if (w == null) throw new ProfileValidationException("work history entry is required");
            YearMonth from = month(w.from(), "from");
            if (from == null) throw new ProfileValidationException("work history 'from' is required (yyyy-MM)");
            YearMonth to = month(w.to(), "to");
            if (from.isAfter(now)) throw new ProfileValidationException("work history cannot start in the future");
            if (to != null && to.isBefore(from)) throw new ProfileValidationException("work history 'to' is before 'from'");
            out.add(new Work(required(w.employer(), "employer", 200), required(w.role(), "role", 120), from.toString(), to == null ? null : to.toString()));
        }
        return List.copyOf(out);
    }

    public static Integer years(Integer y) {
        if (y != null && (y < 0 || y > 80)) throw new ProfileValidationException("years of experience must be between 0 and 80");
        return y;
    }

    public static LocalDate dateOfBirth(LocalDate d, LocalDate today) {
        if (d == null) return null;
        if (d.isAfter(today.minusYears(14)) || d.isBefore(LocalDate.of(1900, 1, 2))) throw new ProfileValidationException("date of birth is out of range");
        return d;
    }

    private static YearMonth month(String v, String what) {
        if (v == null || v.isBlank()) return null;
        try { return YearMonth.parse(v.trim()); } catch (RuntimeException e) { throw new ProfileValidationException("work history '" + what + "' must be yyyy-MM"); }
    }
}
