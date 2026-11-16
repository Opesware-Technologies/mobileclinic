package com.opeshealth.public_health.domain;

import com.opeshealth.public_health.domain.StdFields.Invalid;
import com.opeshealth.public_health.domain.StdFields.Validated;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Immunisation (blueprint module 43) on the WHO recommendations for routine immunization (summary tables; WHO position papers) as a VERSIONED, per-tenant configurable
 * schedule ({@link #CATALOGUE_VERSION}), and on the WHO vaccine storage standard for the cold-chain log (+2 C to +8 C storage range; vaccine vial monitor stages 1-4;
 * the WHO/UNICEF open-vial and wastage reason groups). A national programme that differs from WHO publishes its own schedule: the tenant overrides the catalogue (admin,
 * versioned, audited) and the calculator reads the effective schedule. Entries marked conditional apply only where WHO recommends the vaccine for specific settings
 * (for example OPV birth dose in polio-endemic or high-risk countries, yellow fever in endemic countries, malaria vaccine in moderate-to-high transmission areas).
 * Due/overdue rules: a dose is DUE from max(recommended age date, previous dose date + minimum interval); with a recommended window the dose is OVERDUE the day after
 * the window ends, otherwise OVERDUE after a configurable grace (default 28 days = the WHO minimum interval of 4 weeks between primary-series doses).
 */
public final class EpiStandard {
    private EpiStandard() {}

    public static final String STANDARD = "WHO recommendations for routine immunization - summary tables; WHO vaccine position papers; WHO vaccine storage (+2 C to +8 C)";
    public static final String CATALOGUE_VERSION = "WHO-EPI-2024.1";
    public static final int DEFAULT_GRACE_DAYS = 28;
    public static final Set<String> UNITS = Set.of("days", "weeks", "months", "years");

    public record Age(int value, String unit) {
        public Age {
            if (value < 0 || value > 1200 || !UNITS.contains(unit)) throw new Invalid("age must be a non-negative value with unit days, weeks, months or years");
        }
        public LocalDate from(LocalDate dob) {
            return switch (unit) { case "days" -> dob.plusDays(value); case "weeks" -> dob.plusWeeks(value); case "months" -> dob.plusMonths(value); default -> dob.plusYears(value); };
        }
    }

    /** {@code windowEnd} = last recommended age of the dose (null = open ended); {@code minIntervalDays} = minimum days after the previous dose of the same vaccine. */
    public record Entry(String vaccine, String name, int dose, Age recommended, Age windowEnd, Integer minIntervalDays, boolean conditional, String note) {}

    private static Entry e(String v, String n, int d, int val, String unit, Integer weVal, String weUnit, Integer minInt, boolean cond, String note) {
        return new Entry(v, n, d, new Age(val, unit), weVal == null ? null : new Age(weVal, weUnit), minInt, cond, note);
    }

    public static final List<Entry> DEFAULT_SCHEDULE = List.of(
            e("BCG", "BCG", 1, 0, "days", null, null, null, false, "As soon as possible after birth."),
            e("HEPB", "Hepatitis B birth dose", 1, 0, "days", 1, "days", null, false, "Within 24 hours of birth."),
            e("OPV", "Oral polio vaccine (birth dose)", 0, 0, "days", 14, "days", null, true, "Polio-endemic and high-risk countries only."),
            e("OPV", "Oral polio vaccine", 1, 6, "weeks", null, null, null, false, "Primary series 6, 10, 14 weeks."),
            e("OPV", "Oral polio vaccine", 2, 10, "weeks", null, null, 28, false, null),
            e("OPV", "Oral polio vaccine", 3, 14, "weeks", null, null, 28, false, null),
            e("IPV", "Inactivated polio vaccine", 1, 14, "weeks", null, null, null, false, "At least one IPV dose from 14 weeks."),
            e("IPV", "Inactivated polio vaccine", 2, 9, "months", null, null, 28, true, "Second dose where the national programme schedules two IPV doses."),
            e("DTP-HEPB-HIB", "DTP-HepB-Hib (pentavalent)", 1, 6, "weeks", null, null, null, false, "Primary series from 6 weeks, minimum 4 weeks between doses."),
            e("DTP-HEPB-HIB", "DTP-HepB-Hib (pentavalent)", 2, 10, "weeks", null, null, 28, false, null),
            e("DTP-HEPB-HIB", "DTP-HepB-Hib (pentavalent)", 3, 14, "weeks", null, null, 28, false, null),
            e("DTP", "DTP-containing booster", 4, 12, "months", 23, "months", 180, false, "Booster at 12-23 months."),
            e("DTP", "DTP-containing booster", 5, 4, "years", 7, "years", 180, false, "Booster at 4-7 years."),
            e("TD", "Td booster", 6, 9, "years", 15, "years", 180, false, "Booster at 9-15 years."),
            e("PCV", "Pneumococcal conjugate vaccine", 1, 6, "weeks", null, null, null, false, "3p+0 schedule (6, 10, 14 weeks); a 2p+1 programme overrides this catalogue."),
            e("PCV", "Pneumococcal conjugate vaccine", 2, 10, "weeks", null, null, 28, false, null),
            e("PCV", "Pneumococcal conjugate vaccine", 3, 14, "weeks", null, null, 28, false, null),
            e("ROTA", "Rotavirus vaccine", 1, 6, "weeks", null, null, null, false, "Number of doses (2 or 3) depends on the product."),
            e("ROTA", "Rotavirus vaccine", 2, 10, "weeks", null, null, 28, false, null),
            e("ROTA", "Rotavirus vaccine", 3, 14, "weeks", null, null, 28, true, "Only for three-dose products."),
            e("MCV", "Measles-(rubella) containing vaccine", 1, 9, "months", null, null, null, false, "MCV1 at 9 months where measles is endemic (12 months in elimination settings: override)."),
            e("MCV", "Measles-(rubella) containing vaccine", 2, 15, "months", 18, "months", 28, false, "MCV2 at 15-18 months."),
            e("YF", "Yellow fever", 1, 9, "months", null, null, null, true, "Yellow-fever risk countries; given with MCV1."),
            e("MALARIA", "Malaria vaccine (RTS,S / R21)", 1, 5, "months", null, null, null, true, "Moderate-to-high transmission areas; first dose from 5 months."),
            e("MALARIA", "Malaria vaccine (RTS,S / R21)", 2, 6, "months", null, null, 28, true, null),
            e("MALARIA", "Malaria vaccine (RTS,S / R21)", 3, 7, "months", null, null, 28, true, null),
            e("MALARIA", "Malaria vaccine (RTS,S / R21)", 4, 22, "months", null, null, 365, true, "Fourth dose 12-18 months after the third."),
            e("HPV", "Human papillomavirus vaccine", 1, 9, "years", 14, "years", null, false, "Girls 9-14 years."),
            e("HPV", "Human papillomavirus vaccine", 2, 9, "years", 14, "years", 180, true, "Only where the national programme uses a two-dose schedule."));

    public static List<Map<String, Object>> toMaps(List<Entry> es) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Entry x : es) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("vaccine", x.vaccine()); m.put("name", x.name()); m.put("dose", x.dose());
            m.put("recommendedAge", Map.of("value", x.recommended().value(), "unit", x.recommended().unit()));
            if (x.windowEnd() != null) m.put("windowEnd", Map.of("value", x.windowEnd().value(), "unit", x.windowEnd().unit()));
            if (x.minIntervalDays() != null) m.put("minIntervalDays", x.minIntervalDays());
            m.put("conditional", x.conditional());
            if (x.note() != null) m.put("note", x.note());
            out.add(m);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    public static List<Entry> fromMaps(List<Object> raw) {
        if (raw.isEmpty()) throw new Invalid("entries must not be empty");
        List<Entry> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Object o : raw) {
            if (!(o instanceof Map<?, ?> mm)) throw new Invalid("each entry must be an object");
            Map<String, Object> m = (Map<String, Object>) mm;
            String v = StdFields.str(m, "vaccine", 40, true);
            int dose = StdFields.integer(m, "dose", 0, 20, true);
            if (!seen.add(v + "#" + dose)) throw new Invalid("duplicate vaccine/dose in schedule");
            Age rec = age(StdFields.obj(m, "recommendedAge"), "recommendedAge", true);
            Age we = age(StdFields.obj(m, "windowEnd"), "windowEnd", false);
            if (we != null && we.from(LocalDate.of(2000, 1, 1)).isBefore(rec.from(LocalDate.of(2000, 1, 1)))) throw new Invalid("windowEnd cannot be before recommendedAge");
            Integer mi = StdFields.integer(m, "minIntervalDays", 0, 3650, false);
            Boolean cond = StdFields.bool(m, "conditional");
            out.add(new Entry(v, StdFields.str(m, "name", 120, true), dose, rec, we, mi, cond != null && cond, StdFields.str(m, "note", 300, false)));
        }
        return out;
    }

    private static Age age(Map<String, Object> m, String what, boolean required) {
        if (m == null) { if (required) throw new Invalid(what + " is required"); return null; }
        return new Age(StdFields.integer(m, "value", 0, 1200, true), StdFields.oneOf(m, "unit", UNITS, true));
    }

    public record Given(String vaccine, int dose, LocalDate date) {}

    public record DueItem(String vaccine, int dose, String name, String status, LocalDate dueFrom, LocalDate overdueFrom, LocalDate givenOn, boolean previousDoseMissing) {}

    /** Status per applicable schedule entry: GIVEN, UPCOMING (before the due date), DUE, OVERDUE. */
    public static List<DueItem> calculate(List<Entry> schedule, LocalDate dob, LocalDate asOf, List<Given> given, boolean includeConditional, int graceDays) {
        if (asOf.isBefore(dob)) throw new Invalid("asOf cannot be before the date of birth");
        if (graceDays < 0 || graceDays > 365) throw new Invalid("graceDays must be 0-365");
        Map<String, LocalDate> byDose = new LinkedHashMap<>();
        for (Given g : given) {
            if (g.date().isBefore(dob) || g.date().isAfter(asOf)) throw new Invalid("a vaccination date must be between the date of birth and asOf");
            byDose.merge(g.vaccine() + "#" + g.dose(), g.date(), (a, b) -> a.isBefore(b) ? a : b);
        }
        List<DueItem> out = new ArrayList<>();
        for (Entry x : schedule) {
            if (x.conditional() && !includeConditional) continue;
            LocalDate on = byDose.get(x.vaccine() + "#" + x.dose());
            LocalDate due = x.recommended().from(dob);
            boolean missing = false;
            if (x.minIntervalDays() != null) {
                Optional<Entry> prev = schedule.stream().filter(p -> p.vaccine().equals(x.vaccine()) && p.dose() < x.dose()).max(java.util.Comparator.comparingInt(Entry::dose));
                if (prev.isPresent()) {
                    LocalDate pd = byDose.get(prev.get().vaccine() + "#" + prev.get().dose());
                    if (pd == null) missing = true;
                    else if (pd.plusDays(x.minIntervalDays()).isAfter(due)) due = pd.plusDays(x.minIntervalDays());
                }
            }
            LocalDate overdueFrom = x.windowEnd() != null ? x.windowEnd().from(dob).plusDays(1) : due.plusDays(graceDays);
            if (overdueFrom.isBefore(due)) overdueFrom = due.plusDays(1);
            String st = on != null ? "GIVEN" : asOf.isBefore(due) ? "UPCOMING" : asOf.isBefore(overdueFrom) ? "DUE" : "OVERDUE";
            out.add(new DueItem(x.vaccine(), x.dose(), x.name(), st, due, overdueFrom, on, missing && on == null));
        }
        return out;
    }

    // ---- vaccination + cold-chain records ------------------------------------------------------------------------------------
    public static final Set<String> MOVEMENTS = Set.of("received", "issued", "wastage", "returned", "adjustment_in", "adjustment_out");
    public static final Set<String> WASTAGE_REASONS = Set.of("expired", "vvm_stage_3_or_4", "heat_exposure", "freeze_exposure", "open_vial_policy", "broken_or_spilled", "lost_or_stolen", "other");
    public static final Set<String> IN = Set.of("received", "returned", "adjustment_in");
    public static final BigDecimal STORAGE_MIN_C = new BigDecimal("2"), STORAGE_MAX_C = new BigDecimal("8");

    public static Validated validateVaccination(Map<String, Object> in, Set<String> knownVaccines) {
        Map<String, Object> m = StdFields.copy(in);
        String vac = StdFields.oneOf(m, "vaccine", knownVaccines, true);
        int dose = StdFields.integer(m, "dose", 0, 20, true);
        LocalDate date = StdFields.date(m, "administeredOn", true);
        if (date.isAfter(LocalDate.now(java.time.ZoneOffset.UTC).plusDays(1))) throw new Invalid("administeredOn cannot be in the future");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("definitionVersion", CATALOGUE_VERSION);
        out.put("vaccine", vac); out.put("dose", dose); out.put("administeredOn", date.toString());
        String lot = StdFields.str(m, "lotNumber", 60, false); if (lot != null) out.put("lotNumber", lot);
        String site = StdFields.oneOf(m, "site", Set.of("left_thigh", "right_thigh", "left_upper_arm", "right_upper_arm", "oral", "other"), false); if (site != null) out.put("site", site);
        LocalDate dob = StdFields.date(m, "dateOfBirth", false); if (dob != null) { if (dob.isAfter(date)) throw new Invalid("dateOfBirth cannot be after administeredOn"); out.put("dateOfBirth", dob.toString()); }
        return new Validated(vac, date, "dose_" + dose, "recorded", out);
    }

    public static Validated validateStockLog(Map<String, Object> in, Set<String> knownVaccines) {
        Map<String, Object> m = StdFields.copy(in);
        String vac = StdFields.oneOf(m, "vaccine", knownVaccines, true);
        LocalDate date = StdFields.date(m, "movementDate", true);
        String mv = StdFields.oneOf(m, "movementType", MOVEMENTS, true);
        int qty = StdFields.integer(m, "quantityDoses", 1, 100_000_000, true);
        String lot = StdFields.str(m, "lotNumber", 60, true);
        LocalDate exp = StdFields.date(m, "expiryDate", true);
        if (IN.contains(mv) && "received".equals(mv) && !exp.isAfter(date)) throw new Invalid("a received lot must expire after the movement date");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("definitionVersion", CATALOGUE_VERSION);
        out.put("vaccine", vac); out.put("movementDate", date.toString()); out.put("movementType", mv); out.put("quantityDoses", qty); out.put("lotNumber", lot); out.put("expiryDate", exp.toString());
        String mfr = StdFields.str(m, "manufacturer", 120, false); if (mfr != null) out.put("manufacturer", mfr);
        Integer vvm = StdFields.integer(m, "vvmStage", 1, 4, false);
        if (vvm != null) { out.put("vvmStage", vvm); if (vvm >= 3 && !"wastage".equals(mv) && !"adjustment_out".equals(mv)) out.put("vvmDiscardRequired", true); }
        String reason = StdFields.oneOf(m, "wastageReason", WASTAGE_REASONS, "wastage".equals(mv));
        if (reason != null && !"wastage".equals(mv)) throw new Invalid("wastageReason applies to wastage movements only");
        if (reason != null) out.put("wastageReason", reason);
        String unit = StdFields.str(m, "storageUnitId", 60, false); if (unit != null) out.put("storageUnitId", unit);
        BigDecimal tmin = StdFields.dec(m, "tempMinC", -60, 60, false), tmax = StdFields.dec(m, "tempMaxC", -60, 60, false);
        if (tmin != null && tmax != null && tmin.compareTo(tmax) > 0) throw new Invalid("tempMinC cannot exceed tempMaxC");
        if (tmin != null) out.put("tempMinC", tmin);
        if (tmax != null) out.put("tempMaxC", tmax);
        boolean excursion = tmin != null && tmin.compareTo(STORAGE_MIN_C) < 0 || tmax != null && tmax.compareTo(STORAGE_MAX_C) > 0;
        out.put("temperatureExcursion", excursion);
        Boolean shake = StdFields.bool(m, "shakeTestFailed"); if (shake != null) out.put("shakeTestFailed", shake);
        return new Validated(vac, date, mv, excursion ? "excursion" : "recorded", out);
    }

    public record BalanceRow(String vaccine, String lotNumber, String expiryDate, long balanceDoses, long wastageDoses) {}

    public static long signed(String movement, long qty) { return IN.contains(movement) ? qty : -qty; }
}
