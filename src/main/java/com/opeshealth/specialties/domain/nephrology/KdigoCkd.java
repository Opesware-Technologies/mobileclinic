package com.opeshealth.specialties.domain.nephrology;

import java.math.BigDecimal;

/**
 * CKD classification by GFR category (G1-G5) and albuminuria category (A1-A3) with the KDIGO prognosis heat map.
 * <p>Standard: KDIGO 2012 Clinical Practice Guideline for the Evaluation and Management of Chronic Kidney Disease, Kidney Int Suppl 2013;3(1):1-150 (Tables 3 and 4 / Figure 4),
 * retained in the KDIGO 2024 update, Kidney Int 2024;105(4S):S117-S314. Registered in docs/CERTIFICATION_REGISTER.md as rule KDIGO-CKD-STAGING, status pending.
 * <p>GFR categories (mL/min/1.73 m2): G1 at or above 90; G2 60-89; G3a 45-59; G3b 30-44; G4 15-29; G5 below 15. Albuminuria by ACR (mg/g): A1 below 30; A2 30-300; A3 above 300
 * (mg/mmol: below 3; 3-30; above 30). Heat map risk colours: low, moderately increased, high, very high.
 * <p>This class classifies a SUPPLIED eGFR; it never computes eGFR, and cannot tell whether the abnormality has lasted the three months the definition of CKD requires: the result always
 * says a clinician must review it.
 */
public final class KdigoCkd {
    private KdigoCkd() {}

    public static final String STANDARD = "KDIGO 2012 CKD guideline (Kidney Int Suppl 2013;3:1-150), retained in KDIGO 2024 (Kidney Int 2024;105(4S))";

    public enum Gfr { G1, G2, G3A, G3B, G4, G5;
        public String label() { return name().replace("3A", "3a").replace("3B", "3b"); }
    }
    public enum Alb { A1, A2, A3 }
    public enum Risk { LOW, MODERATELY_INCREASED, HIGH, VERY_HIGH; public String db() { return name().toLowerCase(java.util.Locale.ROOT); } }
    public enum AcrUnit { MG_PER_G, MG_PER_MMOL }

    public record Result(Gfr gfr, Alb albuminuria, Risk risk) {}

    public static Gfr gfrCategory(BigDecimal egfr) {
        if (egfr == null || egfr.signum() < 0) throw new IllegalArgumentException("eGFR must be 0 or more");
        if (egfr.compareTo(BigDecimal.valueOf(90)) >= 0) return Gfr.G1;
        if (egfr.compareTo(BigDecimal.valueOf(60)) >= 0) return Gfr.G2;
        if (egfr.compareTo(BigDecimal.valueOf(45)) >= 0) return Gfr.G3A;
        if (egfr.compareTo(BigDecimal.valueOf(30)) >= 0) return Gfr.G3B;
        if (egfr.compareTo(BigDecimal.valueOf(15)) >= 0) return Gfr.G4;
        return Gfr.G5;
    }

    public static Alb albuminuriaCategory(BigDecimal acr, AcrUnit unit) {
        if (acr == null || acr.signum() < 0) throw new IllegalArgumentException("ACR must be 0 or more");
        BigDecimal low = unit == AcrUnit.MG_PER_G ? BigDecimal.valueOf(30) : BigDecimal.valueOf(3);
        BigDecimal high = unit == AcrUnit.MG_PER_G ? BigDecimal.valueOf(300) : BigDecimal.valueOf(30);
        if (acr.compareTo(low) < 0) return Alb.A1;
        return acr.compareTo(high) <= 0 ? Alb.A2 : Alb.A3;
    }

    /** KDIGO heat map: rows G1..G5, columns A1..A3. */
    public static Risk risk(Gfr g, Alb a) {
        Risk[][] map = {
                {Risk.LOW, Risk.MODERATELY_INCREASED, Risk.HIGH},                       // G1
                {Risk.LOW, Risk.MODERATELY_INCREASED, Risk.HIGH},                       // G2
                {Risk.MODERATELY_INCREASED, Risk.HIGH, Risk.VERY_HIGH},                 // G3a
                {Risk.HIGH, Risk.VERY_HIGH, Risk.VERY_HIGH},                            // G3b
                {Risk.VERY_HIGH, Risk.VERY_HIGH, Risk.VERY_HIGH},                       // G4
                {Risk.VERY_HIGH, Risk.VERY_HIGH, Risk.VERY_HIGH}};                      // G5
        return map[g.ordinal()][a.ordinal()];
    }

    public static Result classify(BigDecimal egfr, Alb albuminuria) {
        Gfr g = gfrCategory(egfr);
        return new Result(g, albuminuria, albuminuria == null ? null : risk(g, albuminuria));
    }
}
