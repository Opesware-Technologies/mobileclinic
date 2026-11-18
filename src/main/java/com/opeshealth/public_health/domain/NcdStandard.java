package com.opeshealth.public_health.domain;

import com.opeshealth.public_health.domain.StdFields.Invalid;
import com.opeshealth.public_health.domain.StdFields.Validated;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * NCD register (hypertension, diabetes) on the WHO STEPwise approach to NCD risk-factor surveillance (STEPS, core items) and the WHO Package of Essential NCD
 * interventions (PEN) / HEARTS.
 * Blood pressure: the 1999 WHO/ISH categories (optimal, normal, high-normal, grade 1-3, isolated systolic hypertension); the category is the HIGHER of the systolic and
 * diastolic categories; hypertension = 140/90 mmHg or above. BP of a visit = STEPS rule: mean of the 2nd and 3rd readings when three are taken, otherwise the mean of the
 * readings available. Control (WHO PEN / HEARTS): treated hypertension is controlled when BP is below 140/90 mmHg.
 * Glycaemia: diabetes = fasting plasma glucose 7.0 mmol/L (126 mg/dL) or above, or HbA1c 6.5 % (48 mmol/mol) or above (WHO 2006/2011; ADA Standards of Care).
 * Intermediate hyperglycaemia: WHO impaired fasting glucose 6.1-6.9 mmol/L; ADA prediabetes fasting glucose 5.6-6.9 mmol/L and HbA1c 5.7-6.4 %. Which scheme applies is
 * configurable (default WHO). Glucose 1 decimal rounding follows the published cut-points (126 mg/dL = 7.0 mmol/L; factor 18.0156). HbA1c IFCC to NGSP:
 * NGSP % = 0.09148 x IFCC mmol/mol + 2.152 (NGSP master equation). Diabetes control: ADA glycaemic goal HbA1c below 7.0 % (no HbA1c: fasting glucose 4.4-7.2 mmol/L,
 * the ADA pre-prandial capillary target 80-130 mg/dL). BMI classes: WHO adult classes (under 18.5, 18.5-24.9, 25.0-29.9 pre-obese, 30.0 or above obese).
 */
public final class NcdStandard {
    private NcdStandard() {}

    public static final String STANDARD = "WHO STEPS core items; WHO PEN / HEARTS; WHO/ISH 1999 BP categories; ADA Standards of Care in Diabetes; WHO diabetes diagnostic criteria (2006, 2011)";
    public static final String CATALOGUE_VERSION = "WHO-STEPS-PEN-2020.1";
    public static final Set<String> CONDITIONS = Set.of("hypertension", "diabetes", "both");
    public static final Set<String> USE = Set.of("current", "former", "never");
    public static final Set<String> SCHEMES = Set.of("WHO", "ADA");
    public static final Set<String> CONTROL = Set.of("controlled", "uncontrolled", "not_assessed");
    private static final BigDecimal MGDL_PER_MMOLL = new BigDecimal("18.0156");

    public record Bp(int sys, int dia, int readings) {}

    public static Bp meanBp(List<int[]> readings) {
        if (readings.isEmpty() || readings.size() > 3) throw new Invalid("bpReadings needs 1 to 3 readings");
        List<int[]> use = readings.size() == 3 ? readings.subList(1, 3) : readings;
        double s = 0, d = 0;
        for (int[] r : use) { s += r[0]; d += r[1]; }
        return new Bp((int) Math.round(s / use.size()), (int) Math.round(d / use.size()), readings.size());
    }

    /** WHO/ISH 1999 category of one reading. */
    public static String bpCategory(int sys, int dia) {
        if (sys >= 140 && dia < 90) return "isolated_systolic_hypertension";
        int s = sys >= 180 ? 6 : sys >= 160 ? 5 : sys >= 140 ? 4 : sys >= 130 ? 3 : sys >= 120 ? 2 : 1;
        int d = dia >= 110 ? 6 : dia >= 100 ? 5 : dia >= 90 ? 4 : dia >= 85 ? 3 : dia >= 80 ? 2 : 1;
        return switch (Math.max(s, d)) {
            case 1 -> "optimal"; case 2 -> "normal"; case 3 -> "high_normal"; case 4 -> "grade_1_hypertension"; case 5 -> "grade_2_hypertension"; default -> "grade_3_hypertension";
        };
    }

    public static boolean hypertensive(int sys, int dia) { return sys >= 140 || dia >= 90; }

    public static BigDecimal toMmolPerL(BigDecimal value, String unit) {
        BigDecimal mmol = switch (unit) {
            case "mmol/L" -> value;
            case "mg/dL" -> value.divide(MGDL_PER_MMOLL, 6, RoundingMode.HALF_UP);
            default -> throw new Invalid("glucose unit must be mmol/L or mg/dL");
        };
        return mmol.setScale(1, RoundingMode.HALF_UP);
    }

    public static BigDecimal toNgsp(BigDecimal value, String unit) {
        BigDecimal pct = switch (unit) {
            case "%" -> value;
            case "mmol/mol" -> value.multiply(new BigDecimal("0.09148")).add(new BigDecimal("2.152"));
            default -> throw new Invalid("HbA1c unit must be % or mmol/mol");
        };
        return pct.setScale(1, RoundingMode.HALF_UP);
    }

    /** diabetes | intermediate_hyperglycaemia (WHO IFG) / prediabetes (ADA) | normal; fasting glucose in mmol/L (1 dp), HbA1c in NGSP % (1 dp); either may be null. */
    public static String glycaemicCategory(BigDecimal fpgMmol, BigDecimal hba1cPct, String scheme) {
        boolean ada = "ADA".equals(scheme);
        if (fpgMmol != null && fpgMmol.compareTo(new BigDecimal("7.0")) >= 0 || hba1cPct != null && hba1cPct.compareTo(new BigDecimal("6.5")) >= 0) return "diabetes";
        BigDecimal lo = ada ? new BigDecimal("5.6") : new BigDecimal("6.1");
        if (fpgMmol != null && fpgMmol.compareTo(lo) >= 0) return ada ? "prediabetes" : "intermediate_hyperglycaemia";
        if (ada && hba1cPct != null && hba1cPct.compareTo(new BigDecimal("5.7")) >= 0) return "prediabetes";
        if (fpgMmol == null && hba1cPct == null) return "not_assessed";
        return "normal";
    }

    public static String bmiClass(BigDecimal bmi) {
        if (bmi.compareTo(new BigDecimal("18.5")) < 0) return "underweight";
        if (bmi.compareTo(new BigDecimal("25.0")) < 0) return "normal";
        if (bmi.compareTo(new BigDecimal("30.0")) < 0) return "pre_obese";
        return "obese";
    }

    public static BigDecimal bmi(BigDecimal kg, BigDecimal cm) {
        BigDecimal m = cm.movePointLeft(2);
        return kg.divide(m.multiply(m), 1, RoundingMode.HALF_UP);
    }

    public static String hypertensionControl(Bp bp) { return bp == null ? "not_assessed" : bp.sys() < 140 && bp.dia() < 90 ? "controlled" : "uncontrolled"; }

    public static String diabetesControl(BigDecimal fpgMmol, BigDecimal hba1cPct) {
        if (hba1cPct != null) return hba1cPct.compareTo(new BigDecimal("7.0")) < 0 ? "controlled" : "uncontrolled";
        if (fpgMmol != null) return fpgMmol.compareTo(new BigDecimal("4.4")) >= 0 && fpgMmol.compareTo(new BigDecimal("7.2")) <= 0 ? "controlled" : "uncontrolled";
        return "not_assessed";
    }

    public static Validated validateEnrolment(Map<String, Object> in) {
        Map<String, Object> m = StdFields.copy(in);
        String cond = StdFields.oneOf(m, "condition", CONDITIONS, true);
        LocalDate enrolled = StdFields.date(m, "enrolmentDate", true);
        Integer age = StdFields.integer(m, "ageYears", 0, 120, true);
        String sex = StdFields.oneOf(m, "sex", Set.of("female", "male"), true);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("definitionVersion", CATALOGUE_VERSION);
        out.put("condition", cond);
        out.put("enrolmentDate", enrolled.toString());
        out.put("ageYears", age);
        out.put("sex", sex);
        String tobacco = StdFields.oneOf(m, "tobaccoUse", USE, false); if (tobacco != null) out.put("tobaccoUse", tobacco);
        String alcohol = StdFields.oneOf(m, "alcoholUse", USE, false); if (alcohol != null) out.put("alcoholUse", alcohol);
        Integer fv = StdFields.integer(m, "fruitVegServingsPerDay", 0, 30, false); if (fv != null) out.put("fruitVegServingsPerDay", fv);
        Integer pa = StdFields.integer(m, "physicalActivityMinPerWeek", 0, 10080, false); if (pa != null) out.put("physicalActivityMinPerWeek", pa);
        BigDecimal h = StdFields.dec(m, "heightCm", 40, 250, false), w = StdFields.dec(m, "weightKg", 2, 400, false), waist = StdFields.dec(m, "waistCm", 20, 300, false);
        if (h != null) out.put("heightCm", h);
        if (w != null) out.put("weightKg", w);
        if (waist != null) out.put("waistCm", waist);
        if (h != null && w != null) { BigDecimal b = bmi(w, h); out.put("bmi", b); out.put("bmiClass", bmiClass(b)); }
        Boolean fam = StdFields.bool(m, "familyHistory"); if (fam != null) out.put("familyHistory", fam);
        Boolean tx = StdFields.bool(m, "onTreatment"); if (tx != null) out.put("onTreatment", tx);
        String glyc = StdFields.oneOf(m, "glycaemicScheme", SCHEMES, false); out.put("glycaemicScheme", glyc == null ? "WHO" : glyc);
        return new Validated(cond, enrolled, cond, "enrolled", out);
    }

    public record VisitResult(Validated validated, String htnControl, String dmControl) {}

    public static VisitResult validateVisit(Map<String, Object> in, String condition, LocalDate enrolmentDate, String scheme) {
        Map<String, Object> m = StdFields.copy(in);
        LocalDate visit = StdFields.date(m, "visitDate", true);
        if (visit.isBefore(enrolmentDate)) throw new Invalid("visitDate cannot be before the enrolment date");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("definitionVersion", CATALOGUE_VERSION);
        out.put("visitDate", visit.toString());
        Bp bp = null;
        List<Object> raw = StdFields.list(m, "bpReadings", 3);
        if (!raw.isEmpty()) {
            List<int[]> rs = new ArrayList<>();
            for (Object o : raw) {
                if (!(o instanceof Map<?, ?> r)) throw new Invalid("bpReadings entries must be objects with systolic and diastolic");
                @SuppressWarnings("unchecked") Map<String, Object> rm = (Map<String, Object>) r;
                int s = StdFields.integer(rm, "systolic", 40, 300, true), d = StdFields.integer(rm, "diastolic", 20, 200, true);
                if (d >= s) throw new Invalid("diastolic must be below systolic");
                rs.add(new int[] {s, d});
            }
            bp = meanBp(rs);
            out.put("bpReadings", raw);
            out.put("bpMeanSystolic", bp.sys());
            out.put("bpMeanDiastolic", bp.dia());
            out.put("bpCategory", bpCategory(bp.sys(), bp.dia()));
        }
        BigDecimal fpg = null, a1c = null;
        Map<String, Object> g = StdFields.obj(m, "fastingGlucose");
        if (g != null) { fpg = toMmolPerL(StdFields.dec(g, "value", 0.5, 2000, true), StdFields.oneOf(g, "unit", Set.of("mmol/L", "mg/dL"), true)); out.put("fastingGlucoseMmolL", fpg); }
        Map<String, Object> h = StdFields.obj(m, "hba1c");
        if (h != null) { a1c = toNgsp(StdFields.dec(h, "value", 2, 200, true), StdFields.oneOf(h, "unit", Set.of("%", "mmol/mol"), true)); out.put("hba1cPercent", a1c); }
        if (fpg != null || a1c != null) out.put("glycaemicCategory", glycaemicCategory(fpg, a1c, scheme));
        BigDecimal w = StdFields.dec(m, "weightKg", 2, 400, false); if (w != null) out.put("weightKg", w);
        Boolean tx = StdFields.bool(m, "onTreatment"); if (tx != null) out.put("onTreatment", tx);
        String adh = StdFields.oneOf(m, "adherence", Set.of("good", "partial", "poor"), false); if (adh != null) out.put("adherence", adh);
        LocalDate next = StdFields.date(m, "nextVisitDate", false);
        if (next != null) { if (next.isBefore(visit)) throw new Invalid("nextVisitDate cannot be before visitDate"); out.put("nextVisitDate", next.toString()); }
        String htn = "hypertension".equals(condition) || "both".equals(condition) ? hypertensionControl(bp) : null;
        String dm = "diabetes".equals(condition) || "both".equals(condition) ? diabetesControl(fpg, a1c) : null;
        if (htn != null) out.put("hypertensionControl", htn);
        if (dm != null) out.put("diabetesControl", dm);
        List<String> parts = new ArrayList<>();
        if (htn != null) parts.add(htn);
        if (dm != null) parts.add(dm);
        String status = parts.contains("uncontrolled") ? "uncontrolled" : parts.contains("not_assessed") ? "not_assessed" : "controlled";
        return new VisitResult(new Validated(condition, visit, bp == null ? "not_assessed" : bpCategory(bp.sys(), bp.dia()), status, out), htn, dm);
    }

    public record VisitLine(String enrolmentId, String condition, LocalDate visitDate, String status, String hypertensionControl, String diabetesControl, LocalDate nextVisitDate) {}

    public record ControlSummary(LocalDate asOf, long enrolled, long withVisit, long controlled, long uncontrolled, long notAssessed, long noVisit, long followUpOverdue, Map<String, Long> hypertension, Map<String, Long> diabetes) {}

    /** Latest visit per enrolment (visits supplied newest first or any order); overdue = latest nextVisitDate before asOf. */
    public static ControlSummary summarise(LocalDate asOf, List<String[]> enrolments, List<VisitLine> visits) {
        Map<String, VisitLine> latest = new LinkedHashMap<>();
        for (VisitLine v : visits) latest.merge(v.enrolmentId(), v, (a, b) -> b.visitDate().isAfter(a.visitDate()) ? b : a);
        long c = 0, u = 0, n = 0, od = 0;
        Map<String, Long> htn = new java.util.TreeMap<>(), dm = new java.util.TreeMap<>();
        for (VisitLine v : latest.values()) {
            switch (v.status()) { case "controlled" -> c++; case "uncontrolled" -> u++; default -> n++; }
            if (v.hypertensionControl() != null) htn.merge(v.hypertensionControl(), 1L, Long::sum);
            if (v.diabetesControl() != null) dm.merge(v.diabetesControl(), 1L, Long::sum);
            if (v.nextVisitDate() != null && v.nextVisitDate().isBefore(asOf)) od++;
        }
        long total = enrolments.size();
        return new ControlSummary(asOf, total, latest.size(), c, u, n, total - latest.size(), od, htn, dm);
    }
}
