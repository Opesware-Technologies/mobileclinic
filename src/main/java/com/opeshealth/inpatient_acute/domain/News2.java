package com.opeshealth.inpatient_acute.domain;

/**
 * National Early Warning Score 2 (checklist 19/21; BR-003). EXACT port of {@code calculateNews2Score} (src/db/wave2Engine.ts:43-84), verified
 * against golden vectors generated from the TypeScript code. CLINICAL-RISK: the TypeScript rule does not implement the NEWS2 specification's
 * "any single parameter scoring 3 requires urgent review" escalation; this port keeps that behaviour unchanged and it is listed for clinical review.
 */
public final class News2 {
    private News2() {}

    public enum Avpu { A, V, P, U }

    public enum Risk { LOW, MEDIUM, HIGH;
        public String db() { return name().toLowerCase(); }
    }

    public record Input(double respiratoryRate, double spo2Pct, boolean onSupplementalO2, double systolicBp, double heartRate, double temperatureCelsius, Avpu avpuLevel) {}

    public record Result(int score, Risk riskLevel, boolean sepsisScreeningRequired) {}

    public static Result score(Input in) {
        int score = 0;

        if (in.respiratoryRate() <= 8 || in.respiratoryRate() >= 25) score += 3;
        else if (in.respiratoryRate() >= 21) score += 2;
        else if (in.respiratoryRate() <= 11) score += 1;

        if (in.spo2Pct() <= 91) score += 3;
        else if (in.spo2Pct() <= 93) score += 2;
        else if (in.spo2Pct() <= 95) score += 1;

        if (in.onSupplementalO2()) score += 2;

        if (in.systolicBp() <= 90 || in.systolicBp() >= 220) score += 3;
        else if (in.systolicBp() <= 100) score += 2;
        else if (in.systolicBp() <= 110) score += 1;

        if (in.heartRate() <= 40 || in.heartRate() >= 131) score += 3;
        else if (in.heartRate() >= 111) score += 2;
        else if (in.heartRate() <= 50 || in.heartRate() >= 91) score += 1;

        if (in.temperatureCelsius() <= 35.0) score += 3;
        else if (in.temperatureCelsius() >= 39.1) score += 2;
        else if (in.temperatureCelsius() <= 36.0 || in.temperatureCelsius() >= 38.1) score += 1;

        if (in.avpuLevel() != Avpu.A) score += 3;

        Risk risk = score >= 7 ? Risk.HIGH : score >= 5 ? Risk.MEDIUM : Risk.LOW;
        return new Result(score, risk, score >= 5);
    }
}
