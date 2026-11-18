package com.opeshealth.public_health.domain;

import com.opeshealth.public_health.domain.StdFields.Invalid;
import com.opeshealth.public_health.domain.StdFields.Validated;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Immunisation register (blueprint module 43): record validation for vaccinations and the cold-chain / vaccine stock log on the WHO vaccine storage standard
 * (+2 C to +8 C storage range; vaccine vial monitor stages 1-4; the WHO/UNICEF open-vial and wastage reason groups).
 * NO immunisation schedule is shipped here. The schedule (vaccines, doses, ages, intervals) is the one the clinic imported as module 24 reference data
 * (WHO routine immunization schedule as the national programme adopts it, with its source and version); the application layer reads it through
 * {@code ImmunisationScheduleSource} and the due/overdue arithmetic is module 24's. Every record carries the version label of the schedule it was validated against.
 */
public final class EpiStandard {
    private EpiStandard() {}

    public static final String STANDARD = "WHO routine immunization schedule as imported by the clinic (source and version recorded with the import); WHO vaccine storage (+2 C to +8 C)";

    // ---- vaccination + cold-chain records ------------------------------------------------------------------------------------
    public static final Set<String> MOVEMENTS = Set.of("received", "issued", "wastage", "returned", "adjustment_in", "adjustment_out");
    public static final Set<String> WASTAGE_REASONS = Set.of("expired", "vvm_stage_3_or_4", "heat_exposure", "freeze_exposure", "open_vial_policy", "broken_or_spilled", "lost_or_stolen", "other");
    public static final Set<String> IN = Set.of("received", "returned", "adjustment_in");
    public static final BigDecimal STORAGE_MIN_C = new BigDecimal("2"), STORAGE_MAX_C = new BigDecimal("8");

    public static Validated validateVaccination(Map<String, Object> in, Set<String> knownVaccines, String scheduleVersion) {
        Map<String, Object> m = StdFields.copy(in);
        String vac = StdFields.oneOf(m, "vaccine", knownVaccines, true);
        int dose = StdFields.integer(m, "dose", 1, 20, true);
        LocalDate date = StdFields.date(m, "administeredOn", true);
        if (date.isAfter(LocalDate.now(java.time.ZoneOffset.UTC).plusDays(1))) throw new Invalid("administeredOn cannot be in the future");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("definitionVersion", scheduleVersion);
        out.put("vaccine", vac); out.put("dose", dose); out.put("administeredOn", date.toString());
        String lot = StdFields.str(m, "lotNumber", 60, false); if (lot != null) out.put("lotNumber", lot);
        String site = StdFields.oneOf(m, "site", Set.of("left_thigh", "right_thigh", "left_upper_arm", "right_upper_arm", "oral", "other"), false); if (site != null) out.put("site", site);
        LocalDate dob = StdFields.date(m, "dateOfBirth", false); if (dob != null) { if (dob.isAfter(date)) throw new Invalid("dateOfBirth cannot be after administeredOn"); out.put("dateOfBirth", dob.toString()); }
        return new Validated(vac, date, "dose_" + dose, "recorded", out);
    }

    public static Validated validateStockLog(Map<String, Object> in, Set<String> knownVaccines, String scheduleVersion) {
        Map<String, Object> m = StdFields.copy(in);
        String vac = StdFields.oneOf(m, "vaccine", knownVaccines, true);
        LocalDate date = StdFields.date(m, "movementDate", true);
        String mv = StdFields.oneOf(m, "movementType", MOVEMENTS, true);
        int qty = StdFields.integer(m, "quantityDoses", 1, 100_000_000, true);
        String lot = StdFields.str(m, "lotNumber", 60, true);
        LocalDate exp = StdFields.date(m, "expiryDate", true);
        if (IN.contains(mv) && "received".equals(mv) && !exp.isAfter(date)) throw new Invalid("a received lot must expire after the movement date");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("definitionVersion", scheduleVersion);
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
