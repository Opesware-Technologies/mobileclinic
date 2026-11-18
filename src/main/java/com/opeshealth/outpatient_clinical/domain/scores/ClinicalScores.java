package com.opeshealth.outpatient_clinical.domain.scores;

import com.opeshealth.outpatient_clinical.domain.ClinicalValidationException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Published bedside scores as pure functions (no I/O, no PHI). Every table below is transcribed from the cited publication; the citation is repeated in
 * docs/CERTIFICATION_REGISTER.md (certification status "pending"). Band boundaries that the publication leaves as a gap between two printed ranges
 * (for example 38.4 / 38.5 degrees C) use the rule "at or above the printed lower bound of the higher band". CLINICAL-RISK: output is decision support only; clinician review required.
 */
public final class ClinicalScores {
    private ClinicalScores() {}

    public static final String REVIEW = "Clinician review required: this value supports, and never replaces, clinical judgement.";

    /** One calculated score with provenance. */
    public record Result(String score, String standard, String version, Integer total, Integer maxTotal, Map<String, Integer> components, String interpretation, List<String> notes, String review) {
        Result(String score, String standard, String version, Integer total, Integer maxTotal, Map<String, Integer> components, String interpretation, List<String> notes) {
            this(score, standard, version, total, maxTotal, components, interpretation, List.copyOf(notes), REVIEW);
        }
    }

    private static ClinicalValidationException bad(String m) { return new ClinicalValidationException(m); }
    private static void range(String name, double v, double lo, double hi) {
        if (Double.isNaN(v) || v < lo || v > hi) throw bad(name + " must be between " + lo + " and " + hi);
    }
    private static <T> T need(T v, String name) { if (v == null) throw bad(name + " is required"); return v; }

    // ---------------------------------------------------------------- Glasgow Coma Scale
    /** Teasdale G, Jennett B. Lancet 1974;2:81-84. Eye 1-4, verbal 1-5, motor 1-6, total 3-15. */
    public static Result gcs(Integer eye, Integer verbal, Integer motor) {
        need(eye, "eye"); need(verbal, "verbal"); need(motor, "motor");
        if (eye < 1 || eye > 4) throw bad("eye must be 1-4");
        if (verbal < 1 || verbal > 5) throw bad("verbal must be 1-5");
        if (motor < 1 || motor > 6) throw bad("motor must be 1-6");
        int t = eye + verbal + motor;
        // Severity banding 13-15 / 9-12 / 3-8 as used for head injury (ATLS 10th ed., 2018; Teasdale 1974).
        String band = t >= 13 ? "mild (13-15)" : t >= 9 ? "moderate (9-12)" : "severe (3-8)";
        var c = new LinkedHashMap<String, Integer>(); c.put("eye", eye); c.put("verbal", verbal); c.put("motor", motor);
        return new Result("gcs", "Glasgow Coma Scale (Teasdale and Jennett, Lancet 1974;2:81-84)", "1974; banding ATLS 10th ed. 2018", t, 15, c, band, List.of());
    }

    // ---------------------------------------------------------------- qSOFA
    /** Seymour CW et al. JAMA 2016;315(8):762-774 (Sepsis-3): respiratory rate >=22, altered mentation (GCS<15), systolic BP <=100; score >=2 flags higher risk. */
    public static Result qsofa(double respiratoryRate, double systolicBp, Integer gcsTotal, Boolean alteredMentation) {
        range("respiratoryRate", respiratoryRate, 0, 120); range("systolicBp", systolicBp, 0, 350);
        boolean altered;
        if (gcsTotal != null) { if (gcsTotal < 3 || gcsTotal > 15) throw bad("gcsTotal must be 3-15"); altered = gcsTotal < 15; }
        else altered = need(alteredMentation, "gcsTotal or alteredMentation");
        var c = new LinkedHashMap<String, Integer>();
        c.put("respiratoryRateGe22", respiratoryRate >= 22 ? 1 : 0);
        c.put("alteredMentation", altered ? 1 : 0);
        c.put("systolicBpLe100", systolicBp <= 100 ? 1 : 0);
        int t = c.values().stream().mapToInt(Integer::intValue).sum();
        return new Result("qsofa", "qSOFA (Seymour et al., JAMA 2016;315:762-774, Sepsis-3)", "Sepsis-3 2016", t, 3, c,
                t >= 2 ? "score 2 or more: higher risk of poor outcome, consider sepsis" : "score below 2: does not exclude sepsis", List.of("A screening prompt, not a diagnosis."));
    }

    // ---------------------------------------------------------------- CURB-65
    /** Lim WS et al. Thorax 2003;58:377-382; risk groups as in BTS guideline (Lim 2009, Thorax 64 Suppl III). */
    public static Result curb65(boolean confusion, double ureaMmolL, double respiratoryRate, double systolicBp, double diastolicBp, int ageYears) {
        range("ureaMmolL", ureaMmolL, 0, 100); range("respiratoryRate", respiratoryRate, 0, 120);
        range("systolicBp", systolicBp, 0, 350); range("diastolicBp", diastolicBp, 0, 250);
        if (ageYears < 0 || ageYears > 150) throw bad("ageYears must be 0-150");
        var c = new LinkedHashMap<String, Integer>();
        c.put("confusion", confusion ? 1 : 0);
        c.put("ureaGt7mmolL", ureaMmolL > 7 ? 1 : 0);                    // BUN > 19 mg/dL
        c.put("respiratoryRateGe30", respiratoryRate >= 30 ? 1 : 0);
        c.put("bloodPressureLow", systolicBp < 90 || diastolicBp <= 60 ? 1 : 0);
        c.put("ageGe65", ageYears >= 65 ? 1 : 0);
        int t = c.values().stream().mapToInt(Integer::intValue).sum();
        String g = t <= 1 ? "group 1 (0-1): lower severity" : t == 2 ? "group 2 (2): intermediate severity" : "group 3 (3-5): high severity";
        return new Result("curb65", "CURB-65 (Lim et al., Thorax 2003;58:377-382)", "2003; BTS 2009 grouping", t, 5, c, g, List.of("Urea in mmol/L (BUN above 19 mg/dL is equivalent)."));
    }

    // ---------------------------------------------------------------- SOFA
    public enum Vasopressor { NONE, DOPAMINE, DOBUTAMINE, EPINEPHRINE, NOREPINEPHRINE }

    /**
     * SOFA inputs; any organ system may be null (not measured) and is then not scored. Units: PaO2/FiO2 in mmHg, platelets x10^3/uL, bilirubin and creatinine mg/dL,
     * vasopressor dose ug/kg/min, urine output mL/day.
     */
    public record SofaInput(Double paO2FiO2, Boolean respiratorySupport, Double plateletsK, Double bilirubinMgDl, Double meanArterialPressure,
                            Vasopressor vasopressor, Double vasopressorDose, Integer gcsTotal, Double creatinineMgDl, Double urineOutputMlDay) {}

    /** Vincent JL et al. Intensive Care Med 1996;22:707-710; table as printed in Singer M et al. JAMA 2016;315:801-810 (Sepsis-3), Table 1. */
    public static Result sofa(SofaInput in) {
        var c = new LinkedHashMap<String, Integer>();
        var notes = new ArrayList<String>();
        if (in.paO2FiO2() != null) {
            range("paO2FiO2", in.paO2FiO2(), 0, 800);
            double r = in.paO2FiO2(); boolean vent = Boolean.TRUE.equals(in.respiratorySupport());
            int s = r >= 400 ? 0 : r >= 300 ? 1 : r >= 200 ? 2 : (r >= 100 ? (vent ? 3 : 2) : (vent ? 4 : 2));
            if (r < 200 && !vent) notes.add("PaO2/FiO2 below 200 scores 3 or 4 only with respiratory support; scored 2 without it.");
            c.put("respiration", s);
        }
        if (in.plateletsK() != null) { range("plateletsK", in.plateletsK(), 0, 2000); double p = in.plateletsK(); c.put("coagulation", p >= 150 ? 0 : p >= 100 ? 1 : p >= 50 ? 2 : p >= 20 ? 3 : 4); }
        if (in.bilirubinMgDl() != null) { range("bilirubinMgDl", in.bilirubinMgDl(), 0, 100); double b = in.bilirubinMgDl(); c.put("liver", b < 1.2 ? 0 : b < 2.0 ? 1 : b < 6.0 ? 2 : b < 12.0 ? 3 : 4); }
        if (in.meanArterialPressure() != null || in.vasopressor() != null && in.vasopressor() != Vasopressor.NONE) {
            var vp = in.vasopressor() == null ? Vasopressor.NONE : in.vasopressor();
            double dose = in.vasopressorDose() == null ? 0 : in.vasopressorDose();
            if (vp != Vasopressor.NONE && in.vasopressorDose() == null) throw bad("vasopressorDose is required with a vasopressor");
            range("vasopressorDose", dose, 0, 100);
            int s;
            switch (vp) {
                case DOPAMINE -> s = dose > 15 ? 4 : dose > 5 ? 3 : 2;
                case DOBUTAMINE -> s = 2;
                case EPINEPHRINE, NOREPINEPHRINE -> s = dose > 0.1 ? 4 : 3;
                default -> { s = need(in.meanArterialPressure(), "meanArterialPressure") >= 70 ? 0 : 1; }
            }
            if (vp != Vasopressor.NONE) s = Math.max(s, 0);
            if (in.meanArterialPressure() != null) range("meanArterialPressure", in.meanArterialPressure(), 0, 250);
            c.put("cardiovascular", s);
        }
        if (in.gcsTotal() != null) { int g = in.gcsTotal(); if (g < 3 || g > 15) throw bad("gcsTotal must be 3-15"); c.put("cns", g == 15 ? 0 : g >= 13 ? 1 : g >= 10 ? 2 : g >= 6 ? 3 : 4); }
        if (in.creatinineMgDl() != null || in.urineOutputMlDay() != null) {
            int s = 0;
            if (in.creatinineMgDl() != null) { range("creatinineMgDl", in.creatinineMgDl(), 0, 50); double k = in.creatinineMgDl(); s = k < 1.2 ? 0 : k < 2.0 ? 1 : k < 3.5 ? 2 : k < 5.0 ? 3 : 4; }
            if (in.urineOutputMlDay() != null) { range("urineOutputMlDay", in.urineOutputMlDay(), 0, 20000); double u = in.urineOutputMlDay(); s = Math.max(s, u < 200 ? 4 : u < 500 ? 3 : 0); }
            c.put("renal", s);
        }
        if (c.isEmpty()) throw bad("at least one organ system must be supplied");
        List<String> missing = new ArrayList<>(List.of("respiration", "coagulation", "liver", "cardiovascular", "cns", "renal"));
        missing.removeAll(c.keySet());
        if (!missing.isEmpty()) notes.add("Not scored (not supplied): " + String.join(", ", missing) + ". The total covers the supplied systems only.");
        notes.add("Bands: liver 12.0 and above, and creatinine 5.0 and above, score 4 (the table prints a gap at the boundary).");
        int t = c.values().stream().mapToInt(Integer::intValue).sum();
        return new Result("sofa", "SOFA (Vincent et al., Intensive Care Med 1996;22:707-710; Singer et al., JAMA 2016;315:801-810, Table 1)", "Sepsis-3 2016", t, 24, c,
                "acute change of 2 or more points from baseline suggests organ dysfunction (Sepsis-3)", notes);
    }

    // ---------------------------------------------------------------- APACHE II
    /**
     * APACHE II inputs. Temperature in degrees C (rectal), MAP mmHg, heart rate, respiratory rate, FiO2 as a fraction, PaO2 mmHg, A-aDO2 mmHg (needed when FiO2 is 0.5 or more),
     * arterial pH (or serum HCO3 mmol/L when no blood gas), Na/K mmol/L, creatinine mg/dL, haematocrit %, WBC x10^3/uL, GCS total.
     */
    public record ApacheInput(Double temperatureC, Double meanArterialPressure, Double heartRate, Double respiratoryRate, Double fio2, Double paO2, Double aaDO2,
                              Double arterialPh, Double serumHco3, Double sodium, Double potassium, Double creatinineMgDl, Boolean acuteRenalFailure, Double haematocrit,
                              Double wbcK, Integer gcsTotal, Integer ageYears, Boolean chronicHealthCondition, String admissionType) {}

    /** Knaus WA, Draper EA, Wagner DP, Zimmerman JE. APACHE II. Crit Care Med 1985;13:818-829, Tables (physiologic ranges, age points, chronic health points). Total 0-71. */
    public static Result apacheII(ApacheInput in) {
        var c = new LinkedHashMap<String, Integer>();
        double temp = need(in.temperatureC(), "temperatureC"); range("temperatureC", temp, 20, 45);
        c.put("temperature", temp >= 41 ? 4 : temp >= 39 ? 3 : temp >= 38.5 ? 1 : temp >= 36 ? 0 : temp >= 34 ? 1 : temp >= 32 ? 2 : temp >= 30 ? 3 : 4);
        double map = need(in.meanArterialPressure(), "meanArterialPressure"); range("meanArterialPressure", map, 0, 300);
        c.put("meanArterialPressure", map >= 160 ? 4 : map >= 130 ? 3 : map >= 110 ? 2 : map >= 70 ? 0 : map >= 50 ? 2 : 4);
        double hr = need(in.heartRate(), "heartRate"); range("heartRate", hr, 0, 300);
        c.put("heartRate", hr >= 180 ? 4 : hr >= 140 ? 3 : hr >= 110 ? 2 : hr >= 70 ? 0 : hr >= 55 ? 2 : hr >= 40 ? 3 : 4);
        double rr = need(in.respiratoryRate(), "respiratoryRate"); range("respiratoryRate", rr, 0, 120);
        c.put("respiratoryRate", rr >= 50 ? 4 : rr >= 35 ? 3 : rr >= 25 ? 1 : rr >= 12 ? 0 : rr >= 10 ? 1 : rr >= 6 ? 2 : 4);
        double fio2 = need(in.fio2(), "fio2"); range("fio2", fio2, 0.21, 1.0);
        if (fio2 >= 0.5) { double a = need(in.aaDO2(), "aaDO2 (required when fio2 is 0.5 or more)"); range("aaDO2", a, 0, 800); c.put("oxygenation", a >= 500 ? 4 : a >= 350 ? 3 : a >= 200 ? 2 : 0); }
        else { double p = need(in.paO2(), "paO2 (required when fio2 is below 0.5)"); range("paO2", p, 0, 700); c.put("oxygenation", p > 70 ? 0 : p >= 61 ? 1 : p >= 55 ? 3 : 4); }
        if (in.arterialPh() != null) { double ph = in.arterialPh(); range("arterialPh", ph, 6.5, 8.0); c.put("acidBase", ph >= 7.7 ? 4 : ph >= 7.6 ? 3 : ph >= 7.5 ? 1 : ph >= 7.33 ? 0 : ph >= 7.25 ? 2 : ph >= 7.15 ? 3 : 4); }
        else { double h = need(in.serumHco3(), "arterialPh or serumHco3"); range("serumHco3", h, 0, 80); c.put("acidBase", h >= 52 ? 4 : h >= 41 ? 3 : h >= 32 ? 1 : h >= 22 ? 0 : h >= 18 ? 2 : h >= 15 ? 3 : 4); }
        double na = need(in.sodium(), "sodium"); range("sodium", na, 60, 250);
        c.put("sodium", na >= 180 ? 4 : na >= 160 ? 3 : na >= 155 ? 2 : na >= 150 ? 1 : na >= 130 ? 0 : na >= 120 ? 2 : na >= 111 ? 3 : 4);
        double k = need(in.potassium(), "potassium"); range("potassium", k, 0.5, 12);
        c.put("potassium", k >= 7 ? 4 : k >= 6 ? 3 : k >= 5.5 ? 1 : k >= 3.5 ? 0 : k >= 3 ? 1 : k >= 2.5 ? 2 : 4);
        double cr = need(in.creatinineMgDl(), "creatinineMgDl"); range("creatinineMgDl", cr, 0, 50);
        int crp = cr >= 3.5 ? 4 : cr >= 2.0 ? 3 : cr >= 1.5 ? 2 : cr >= 0.6 ? 0 : 2;
        if (Boolean.TRUE.equals(in.acuteRenalFailure())) crp *= 2;                // "double point score for acute renal failure" (Knaus 1985)
        c.put("creatinine", crp);
        double hct = need(in.haematocrit(), "haematocrit"); range("haematocrit", hct, 5, 80);
        c.put("haematocrit", hct >= 60 ? 4 : hct >= 50 ? 2 : hct >= 46 ? 1 : hct >= 30 ? 0 : hct >= 20 ? 2 : 4);
        double w = need(in.wbcK(), "wbcK"); range("wbcK", w, 0, 500);
        c.put("whiteBloodCells", w >= 40 ? 4 : w >= 20 ? 2 : w >= 15 ? 1 : w >= 3 ? 0 : w >= 1 ? 2 : 4);
        int g = need(in.gcsTotal(), "gcsTotal"); if (g < 3 || g > 15) throw bad("gcsTotal must be 3-15");
        c.put("glasgowComaScale", 15 - g);
        int aps = c.values().stream().mapToInt(Integer::intValue).sum();
        int age = need(in.ageYears(), "ageYears"); if (age < 0 || age > 150) throw bad("ageYears must be 0-150");
        int agePts = age <= 44 ? 0 : age <= 54 ? 2 : age <= 64 ? 3 : age <= 74 ? 5 : 6;
        int chronic = 0;
        if (Boolean.TRUE.equals(in.chronicHealthCondition())) {
            String t = need(in.admissionType(), "admissionType (required with a chronic health condition)");
            chronic = switch (t) { case "elective_postoperative" -> 2; case "nonoperative", "emergency_postoperative" -> 5; default -> throw bad("admissionType must be elective_postoperative, emergency_postoperative or nonoperative"); };
        }
        var out = new LinkedHashMap<String, Integer>(c);
        out.put("acutePhysiologyScore", aps); out.put("agePoints", agePts); out.put("chronicHealthPoints", chronic);
        int total = aps + agePts + chronic;
        return new Result("apache_ii", "APACHE II (Knaus et al., Crit Care Med 1985;13:818-829)", "1985", total, 71, out,
                "higher totals indicate higher illness severity; a predicted mortality needs the diagnostic-category weight and is not computed here",
                List.of("Use the worst value in the first 24 hours of ICU admission. Boundaries between printed ranges: at or above the lower bound of the higher band."));
    }

    // ---------------------------------------------------------------- renal function
    public record RenalResult(String method, String standard, String version, double value, String unit, String review, List<String> notes) {}

    /** Cockcroft DW, Gault MH. Nephron 1976;16:31-41: (140 - age) x weight / (72 x SCr) x 0.85 if female; mL/min. The weight to use (actual, ideal, adjusted) is a clinical choice made by the caller. */
    public static RenalResult cockcroftGault(int ageYears, double weightKg, double creatinineMgDl, boolean female) {
        if (ageYears < 18 || ageYears > 120) throw bad("ageYears must be 18-120 (adult equation)");
        range("weightKg", weightKg, 20, 400); range("creatinineMgDl", creatinineMgDl, 0.1, 30);
        double v = (140.0 - ageYears) * weightKg / (72.0 * creatinineMgDl) * (female ? 0.85 : 1.0);
        return new RenalResult("cockcroft_gault", "Cockcroft-Gault (Cockcroft and Gault, Nephron 1976;16:31-41)", "1976", Math.max(0, v), "mL/min", REVIEW,
                List.of("Creatinine clearance, not normalised to body surface area. The weight supplied is used as given."));
    }

    /** Inker LA et al. N Engl J Med 2021;385:1737-1749 (CKD-EPI creatinine equation, race-free): 142 x min(Scr/k,1)^a x max(Scr/k,1)^-1.200 x 0.9938^age x 1.012 if female. mL/min/1.73 m2. */
    public static RenalResult ckdEpi2021(int ageYears, double creatinineMgDl, boolean female) {
        if (ageYears < 18 || ageYears > 120) throw bad("ageYears must be 18-120 (adult equation)");
        range("creatinineMgDl", creatinineMgDl, 0.1, 30);
        double kappa = female ? 0.7 : 0.9, alpha = female ? -0.241 : -0.302;
        double r = creatinineMgDl / kappa;
        double v = 142.0 * Math.pow(Math.min(r, 1.0), alpha) * Math.pow(Math.max(r, 1.0), -1.200) * Math.pow(0.9938, ageYears) * (female ? 1.012 : 1.0);
        return new RenalResult("ckd_epi_2021", "CKD-EPI 2021 creatinine equation (Inker et al., N Engl J Med 2021;385:1737-1749)", "2021 (race-free)", v, "mL/min/1.73 m2", REVIEW,
                List.of("Valid for adults with creatinine in steady state."));
    }
}
