package com.opeshealth.inpatient_acute.domain.paediatrics;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Due / overdue logic of an immunisation schedule that the clinic IMPORTED (WHO Expanded Programme on Immunization schedule as the clinic's national variant; module 24).
 * The schedule content (vaccines, number of doses, ages, intervals) is configuration and is never shipped: this class only does the date arithmetic against the date of birth.
 * Per dose: not given and age below the due age = UPCOMING; from the due age (and not before the minimum interval after the previous dose of the same vaccine) = DUE;
 * after the dose's own overdue-after age = OVERDUE; a dose with no overdue age is never overdue. A recorded dose is GIVEN. Dates are calendar dates, age in completed days.
 * Cited: WHO, "Immunization schedules" / "Recommendations for routine immunization - summary tables" (WHO IVB, edition recorded with each import). See docs/CERTIFICATION_REGISTER.md PAED-006..PAED-008.
 */
public final class EpiSchedule {
    private EpiSchedule() {}

    public enum Status { GIVEN, UPCOMING, DUE, OVERDUE }

    public record Dose(String vaccineCode, int doseNumber, String label, int minAgeDays, int dueAgeDays, Integer overdueAfterDays, Integer minIntervalDays) {}

    public record Given(String vaccineCode, int doseNumber, LocalDate givenOn) {}

    public record Result(Dose dose, Status status, LocalDate dueOn, LocalDate overdueFrom, LocalDate givenOn) {}

    /** Problem with an imported dose list, or null. */
    public static String validate(List<Dose> doses) {
        if (doses == null || doses.isEmpty()) return "at least 1 dose is required";
        if (doses.size() > 500) return "too many doses (max 500)";
        Set<String> seen = new HashSet<>();
        for (Dose d : doses) {
            if (d.vaccineCode() == null || !d.vaccineCode().matches("^[A-Za-z0-9][A-Za-z0-9_.-]{0,39}$")) return "vaccineCode must be 1-40 letters, digits, '.', '_' or '-'";
            if (d.doseNumber() < 1 || d.doseNumber() > 20) return d.vaccineCode() + ": doseNumber must be 1-20";
            if (!seen.add(d.vaccineCode() + "#" + d.doseNumber())) return d.vaccineCode() + " dose " + d.doseNumber() + " is listed twice";
            if (d.label() == null || d.label().isBlank() || d.label().length() > 200) return d.vaccineCode() + ": label is required (max 200)";
            if (d.minAgeDays() < 0 || d.dueAgeDays() < d.minAgeDays()) return d.vaccineCode() + " dose " + d.doseNumber() + ": minAgeDays must be 0 or more and not above dueAgeDays";
            if (d.overdueAfterDays() != null && d.overdueAfterDays() < d.dueAgeDays()) return d.vaccineCode() + " dose " + d.doseNumber() + ": overdueAfterDays cannot be below dueAgeDays";
            if (d.minIntervalDays() != null && d.minIntervalDays() < 0) return d.vaccineCode() + " dose " + d.doseNumber() + ": minIntervalDays must be 0 or more";
        }
        return null;
    }

    public static List<Result> assess(List<Dose> schedule, LocalDate dob, LocalDate asOf, List<Given> given) {
        Map<String, LocalDate> byKey = new HashMap<>();
        for (Given g : given) byKey.merge(g.vaccineCode() + "#" + g.doseNumber(), g.givenOn(), (a, b) -> a.isBefore(b) ? a : b);
        if (asOf.isBefore(dob)) throw new IllegalArgumentException("asOf is before the date of birth");
        List<Result> out = new ArrayList<>();
        for (Dose d : schedule) {
            LocalDate gv = byKey.get(d.vaccineCode() + "#" + d.doseNumber());
            LocalDate dueOn = dob.plusDays(d.dueAgeDays());
            LocalDate earliest = dob.plusDays(d.minAgeDays());
            LocalDate prev = byKey.get(d.vaccineCode() + "#" + (d.doseNumber() - 1));
            if (prev != null && d.minIntervalDays() != null) {
                LocalDate byInterval = prev.plusDays(d.minIntervalDays());
                if (byInterval.isAfter(earliest)) earliest = byInterval;
                if (byInterval.isAfter(dueOn)) dueOn = byInterval;
            }
            LocalDate overdueFrom = d.overdueAfterDays() == null ? null : dob.plusDays((long) d.overdueAfterDays() + 1);
            if (overdueFrom != null && overdueFrom.isBefore(dueOn)) overdueFrom = dueOn.plusDays(1);
            Status st;
            if (gv != null) st = Status.GIVEN;
            else if (asOf.isBefore(dueOn) || asOf.isBefore(earliest)) st = Status.UPCOMING;
            else if (overdueFrom != null && !asOf.isBefore(overdueFrom)) st = Status.OVERDUE;
            else st = Status.DUE;
            out.add(new Result(d, st, dueOn, overdueFrom, gv));
        }
        return out;
    }
}
