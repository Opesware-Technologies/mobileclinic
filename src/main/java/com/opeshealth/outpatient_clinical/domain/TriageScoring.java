package com.opeshealth.outpatient_clinical.domain;

import static com.opeshealth.outpatient_clinical.domain.JsNumber.str;
import static com.opeshealth.outpatient_clinical.domain.Vitals.has;

import java.util.ArrayList;
import java.util.List;

/**
 * Automated triage score (checklist 5/20; BR-001). EXACT port of {@code offlineDb.calculateAutomatedTriageScore}
 * (src/db/offlineSqlEngine.ts:1746-1925), verified against thousands of golden vectors generated from the TypeScript code
 * (ClinicalRulesParityTest). No threshold, weight or text has been changed. CLINICAL-RISK: owner clinical review pending.
 *
 * <p>W1 defect fixes (D1005, D1006): the emergency override reads coded conditions, not English trigger text; a recorded 0 is a recorded value (only null/NaN mean
 * "not recorded"). Known quirks kept on purpose (docs/CLINICAL_REVIEW_TODO.md): age is not used (no paediatric ranges); a pain score of 0..10 is not validated here.
 * Presentation (CSS classes) is deliberately NOT part of this domain result: the frontend derives it from {@link Acuity}.
 */
public final class TriageScoring {
    private TriageScoring() {}

    public enum Acuity { EMERGENCY, URGENT, ROUTINE;
        public String db() { return name().toLowerCase(); }
    }

    /** Coded critical conditions. The emergency override reads THESE codes, never the English text of a trigger (W1 defect fix, D1005). */
    public enum Condition { CRITICAL_HYPOXEMIA, HYPERTENSIVE_CRISIS, CIRCULATORY_SHOCK, HYPERPYREXIA, HYPERGLYCEMIC_CRISIS }

    public record Result(int score, Acuity acuity, String label, List<String> triggers, String rationale, String recommendedAction, List<Condition> conditions) {
        public Result(int score, Acuity acuity, String label, List<String> triggers, String rationale, String recommendedAction) {
            this(score, acuity, label, triggers, rationale, recommendedAction, List.of());
        }
    }

    public static Result score(Vitals vitals, int painScore) {
        int score = 0;
        List<String> triggers = new ArrayList<>();
        List<Condition> conditions = new ArrayList<>();

        if (vitals == null) {
            if (painScore >= 8) {
                return new Result(4, Acuity.URGENT, "Urgent Priority", List.of("Severe Pain Score: " + painScore + "/10"),
                        "Severe acute discomfort with unassessed vital signs. Immediate clinical review warranted.",
                        "Expedite pre-consultation intake and prioritize pain management.");
            }
            return new Result(1, Acuity.ROUTINE, "Routine Consultation", List.of("Awaiting vital sign entry"),
                    "Standard outpatient presentation with no acute distress reported.", "Proceed through standard mobile clinic triage workflow.");
        }

        // 1. Blood pressure (systolic)
        if (has(vitals.systolicBp())) {
            double v = vitals.systolicBp();
            if (v >= 200) { score += 4; conditions.add(Condition.HYPERTENSIVE_CRISIS); triggers.add("Hypertensive Urgency/Crisis: SBP " + str(v) + " mmHg (≥200)"); }
            else if (v >= 170) { score += 3; triggers.add("Severe Hypertension: SBP " + str(v) + " mmHg (≥170)"); }
            else if (v >= 145) { score += 1; triggers.add("Stage 1-2 Hypertension: SBP " + str(v) + " mmHg (≥145)"); }
            else if (v < 80) { score += 4; conditions.add(Condition.CIRCULATORY_SHOCK); triggers.add("Circulatory Shock / Severe Hypotension: SBP " + str(v) + " mmHg (<80)"); }
            else if (v < 90) { score += 2; triggers.add("Hypotension: SBP " + str(v) + " mmHg (<90)"); }
        }

        // 2. Heart rate
        if (has(vitals.heartRate())) {
            double v = vitals.heartRate();
            if (v >= 135) { score += 3; triggers.add("Severe Tachycardia: HR " + str(v) + " bpm (≥135)"); }
            else if (v >= 115) { score += 2; triggers.add("Marked Tachycardia: HR " + str(v) + " bpm (≥115)"); }
            else if (v >= 100) { score += 1; triggers.add("Mild Tachycardia: HR " + str(v) + " bpm (≥100)"); }
            else if (v < 45) { score += 3; triggers.add("Severe Bradycardia: HR " + str(v) + " bpm (<45)"); }
            else if (v < 55) { score += 1; triggers.add("Bradycardia: HR " + str(v) + " bpm (<55)"); }
        }

        // 3. Oxygen saturation
        if (has(vitals.spO2Percent())) {
            double v = vitals.spO2Percent();
            if (v < 90) { score += 4; conditions.add(Condition.CRITICAL_HYPOXEMIA); triggers.add("Critical Hypoxemia: SpO2 " + str(v) + "% (<90%)"); }
            else if (v <= 93) { score += 2; triggers.add("Moderate Hypoxemia: SpO2 " + str(v) + "% (90-93%)"); }
            else if (v <= 95) { score += 1; triggers.add("Sub-optimal Oxygenation: SpO2 " + str(v) + "% (94-95%)"); }
        }

        // 4. Core temperature
        if (has(vitals.temperatureC())) {
            double v = vitals.temperatureC();
            if (v >= 39.5) { score += 3; conditions.add(Condition.HYPERPYREXIA); triggers.add("Hyperpyrexia: Temp " + str(v) + "°C (≥39.5°C)"); }
            else if (v >= 38.5) { score += 2; triggers.add("High Fever / Sepsis Risk: Temp " + str(v) + "°C (≥38.5°C)"); }
            else if (v >= 37.8) { score += 1; triggers.add("Low-Grade Pyrexia: Temp " + str(v) + "°C (≥37.8°C)"); }
            else if (v < 35.0) { score += 3; triggers.add("Hypothermia: Temp " + str(v) + "°C (<35.0°C)"); }
        }

        // 5. Blood glucose
        if (has(vitals.bloodGlucoseMgDl())) {
            double v = vitals.bloodGlucoseMgDl();
            if (v < 50) { score += 4; triggers.add("Severe Hypoglycemia: Glucose " + str(v) + " mg/dL (<50)"); }
            else if (v >= 350) { score += 3; conditions.add(Condition.HYPERGLYCEMIC_CRISIS); triggers.add("Hyperglycemic Crisis: Glucose " + str(v) + " mg/dL (≥350)"); }
            else if (v >= 220) { score += 2; triggers.add("Marked Hyperglycemia: Glucose " + str(v) + " mg/dL (≥220)"); }
        }

        // 6. Respiratory rate
        if (has(vitals.respiratoryRate())) {
            double v = vitals.respiratoryRate();
            if (v >= 32) { score += 3; triggers.add("Severe Tachypnea: Resp " + str(v) + " bpm (≥32)"); }
            else if (v >= 24) { score += 1; triggers.add("Tachypnea: Resp " + str(v) + " bpm (≥24)"); }
            else if (v < 9) { score += 4; triggers.add("Severe Bradypnea / Respiratory Failure: Resp " + str(v) + " bpm (<9)"); }
        }

        // 7. Pain score
        if (painScore >= 8) { score += 2; triggers.add("Intense Pain: " + painScore + "/10"); }
        else if (painScore >= 5) { score += 1; triggers.add("Moderate Pain: " + painScore + "/10"); }

        boolean overrideEmergency = !conditions.isEmpty();
        if (score >= 4 || overrideEmergency) {
            return new Result(score, Acuity.EMERGENCY, "Immediate / Red Priority",
                    triggers.isEmpty() ? List.of("Composite MEWS critical threshold reached") : List.copyOf(triggers),
                    "Critical vital sign deviation indicating acute physiological decompensation or life threat.",
                    "Immediate MD evaluation, rapid stabilization, and prepare transfer/resuscitation if required.", List.copyOf(conditions));
        }
        if (score >= 2 || !triggers.isEmpty()) {
            return new Result(score, Acuity.URGENT, "Urgent / Yellow Priority", List.copyOf(triggers),
                    "Abnormal vital signs present requiring expedited clinical review within 30-45 minutes.",
                    "Prioritize in consultation queue and monitor vital signs every 30 minutes.");
        }
        return new Result(score, Acuity.ROUTINE, "Routine / Green Priority", List.of("Vital signs within normal physiological limits"),
                "Stable physiological baseline suitable for standard outpatient field consultation.",
                "Proceed through standard mobile clinic intake and nurse pre-consultation.");
    }
}
