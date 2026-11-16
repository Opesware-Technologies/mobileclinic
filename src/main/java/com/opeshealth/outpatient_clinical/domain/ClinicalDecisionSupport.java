package com.opeshealth.outpatient_clinical.domain;

import static com.opeshealth.outpatient_clinical.domain.JsNumber.str;
import static com.opeshealth.outpatient_clinical.domain.Vitals.has;

import java.util.ArrayList;
import java.util.List;

/**
 * Clinical decision-support alerts from vital signs (checklist 10; BR-002). EXACT port of {@code offlineDb.evaluateCdsRules}
 * (src/db/offlineSqlEngine.ts:1641-1739), verified against golden vectors generated from the TypeScript code. Texts, thresholds and the
 * alert order are unchanged, including the recommendation wording (CLINICAL-RISK: needs sign-off before relying on it), EXCEPT (W1): the hypertensive-crisis
 * message punctuation slip is fixed (D1007) and every alert carries the notice "clinician review required, not a treatment order" (D1008). The rules run only
 * behind the per-tenant gate {@code decision_support_alerts}. Zero is a recorded value (D1006).
 * Alert ids (time-based in TypeScript) are assigned by the caller, not by this rule.
 */
public final class ClinicalDecisionSupport {
    private ClinicalDecisionSupport() {}

    public enum Type { SEPSIS, DEHYDRATION, HYPOXIA, HYPERGLYCEMIA, HYPERTENSION;
        public String db() { return name().toLowerCase(); }
    }

    public enum Severity { WARNING, CRITICAL;
        public String db() { return name().toLowerCase(); }
    }

    /** Carried by every alert (W1, D1008): an alert is decision support for a clinician, never an automatic treatment order. */
    public static final String CLINICIAN_REVIEW_NOTICE = "Clinician review required. This alert is decision support only and is not a treatment order.";

    public record Alert(Type type, Severity severity, String title, String message, String recommendation, List<String> triggeredBy, String notice) {
        public Alert(Type type, Severity severity, String title, String message, String recommendation, List<String> triggeredBy) {
            this(type, severity, title, message, recommendation, triggeredBy, CLINICIAN_REVIEW_NOTICE);
        }
    }

    /** The three texts of an alert; {@code {v}} in message and triggers is the measured value, {@code {t}} the computed threshold. */
    public record Text(String title, String message, String recommendation) {}

    public record Sepsis(double tempAbove, double tempBelow, double hrAbove, double rrAbove, double sbpAtMost, int minCriteria, double qsofaSbpAtMost, double qsofaRrAtLeast,
                         String tempText, String hrText, String rrText, String sbpText, Text text) {}

    public record Dehydration(int paediatricAgeBelow, int youngAgeBelow, double hrAboveYoung, double hrAboveOlder, int hypotensionBase, int hypotensionPerYear, double adultHrAbove, double adultSbpBelow,
                              int minCriteria, String paediatricHrText, String paediatricSbpText, String adultHrText, String adultSbpText, Text text) {}

    public record Hypoxia(double criticalBelow, double warningBelow, String trigger, Text critical, Text warning) {}

    public record Single(double threshold, String trigger, Text text) {}

    /** Everything configurable in the decision-support alerts (BR-002). The clinician-review notice and "alert is not an order" are NOT parameters (D1008, code). */
    public record Params(Sepsis sepsis, Dehydration dehydration, Hypoxia hypoxia, Single hyperglycaemia, Single hypertension) {
        /** The legacy-ported default (version 0, "legacy-ported, owner-provisional"). */
        public static Params legacy() { return LEGACY; }
    }

    private static final Params LEGACY = new Params(
            new Sepsis(38.3, 36, 90, 20, 100, 3, 100, 22, "Abnormal Temp: {v}°C", "Tachycardia: {v} bpm", "Tachypnea: {v} bpm", "Low SBP: {v} mmHg",
                    new Text("Sepsis Risk Detected", "Patient meets 3+ SIRS criteria or qSOFA positive (Low BP + High RR). High risk of systemic infection.",
                            "Immediate clinician review. Start IV fluids and broad-spectrum antibiotics per MINSANTE protocol. Consider urgent transfer.")),
            new Dehydration(15, 5, 140, 120, 70, 2, 110, 90, 2, "Marked Tachycardia: {v} bpm", "Pediatric Hypotension: {v} mmHg (<{t})", "High HR: {v} bpm", "Low SBP: {v} mmHg",
                    new Text("Severe Dehydration / Shock", "Physiological signs indicate potential hypovolemic shock or severe fluid loss.",
                            "Assess skin turgor and capillary refill. Initiate IV rehydration (Normal Saline/Ringer's) immediately.")),
            new Hypoxia(90, 94, "SpO2: {v}%",
                    new Text("Critical Hypoxia Detected", "Oxygen saturation is critically low ({v}%).", "Administer high-flow oxygen immediately. Monitor respiratory effort and airway patency."),
                    new Text("Moderate Hypoxia", "Oxygen saturation is below normal ({v}%).", "Monitor SpO2 closely. Position patient for optimal ventilation.")),
            new Single(300, "Glucose: {v} mg/dL", new Text("Hyperglycemic Crisis (Potential DKA)", "Blood glucose is critically high ({v} mg/dL).",
                    "Check for ketones if available. Assess for Kussmaul breathing. Hydrate and consult for insulin therapy.")),
            new Single(180, "SBP: {v} mmHg", new Text("Hypertensive Crisis", "SBP is critically high ({v} mmHg); risk of end-organ damage.",
                    "Immediate bed rest. Assess for headache or vision changes. Controlled BP reduction required.")));

    private static String f(String template, double v) { return template.replace("{v}", str(v)); }

    /** The legacy-ported default policy. */
    public static List<Alert> evaluate(Vitals v, int age) { return evaluate(v, age, LEGACY); }

    public static List<Alert> evaluate(Vitals v, int age, Params p) {
        List<Alert> alerts = new ArrayList<>();
        Double sbp = v.systolicBp(), hr = v.heartRate(), temp = v.temperatureC(), rr = v.respiratoryRate(), glucose = v.bloodGlucoseMgDl(), spo2 = v.spO2Percent();

        // 1. Sepsis (SIRS / qSOFA)
        Sepsis sp = p.sepsis();
        List<String> sepsis = new ArrayList<>();
        if (has(temp) && (temp > sp.tempAbove() || temp < sp.tempBelow())) sepsis.add(f(sp.tempText(), temp));
        if (has(hr) && hr > sp.hrAbove()) sepsis.add(f(sp.hrText(), hr));
        if (has(rr) && rr > sp.rrAbove()) sepsis.add(f(sp.rrText(), rr));
        if (has(sbp) && sbp <= sp.sbpAtMost()) sepsis.add(f(sp.sbpText(), sbp));
        if (sepsis.size() >= sp.minCriteria() || (has(sbp) && sbp <= sp.qsofaSbpAtMost() && has(rr) && rr >= sp.qsofaRrAtLeast())) {
            alerts.add(new Alert(Type.SEPSIS, Severity.CRITICAL, sp.text().title(), sp.text().message(), sp.text().recommendation(), List.copyOf(sepsis)));
        }

        // 2. Severe dehydration / shock
        Dehydration d = p.dehydration();
        List<String> dehydration = new ArrayList<>();
        if (age < d.paediatricAgeBelow()) {
            if (has(hr) && ((age < d.youngAgeBelow() && hr > d.hrAboveYoung()) || (age >= d.youngAgeBelow() && hr > d.hrAboveOlder()))) dehydration.add(f(d.paediatricHrText(), hr));
            int hypotensionThreshold = d.hypotensionBase() + d.hypotensionPerYear() * age;
            if (has(sbp) && sbp < hypotensionThreshold) dehydration.add(f(d.paediatricSbpText(), sbp).replace("{t}", String.valueOf(hypotensionThreshold)));
        } else {
            if (has(hr) && hr > d.adultHrAbove()) dehydration.add(f(d.adultHrText(), hr));
            if (has(sbp) && sbp < d.adultSbpBelow()) dehydration.add(f(d.adultSbpText(), sbp));
        }
        if (dehydration.size() >= d.minCriteria()) {
            alerts.add(new Alert(Type.DEHYDRATION, Severity.CRITICAL, d.text().title(), d.text().message(), d.text().recommendation(), List.copyOf(dehydration)));
        }

        // 3. Hypoxia
        Hypoxia h = p.hypoxia();
        if (has(spo2) && spo2 < h.criticalBelow()) {
            alerts.add(new Alert(Type.HYPOXIA, Severity.CRITICAL, h.critical().title(), f(h.critical().message(), spo2), h.critical().recommendation(), List.of(f(h.trigger(), spo2))));
        } else if (has(spo2) && spo2 < h.warningBelow()) {
            alerts.add(new Alert(Type.HYPOXIA, Severity.WARNING, h.warning().title(), f(h.warning().message(), spo2), h.warning().recommendation(), List.of(f(h.trigger(), spo2))));
        }

        // 4. Hyperglycemic crisis
        Single g = p.hyperglycaemia();
        if (has(glucose) && glucose > g.threshold()) {
            alerts.add(new Alert(Type.HYPERGLYCEMIA, Severity.CRITICAL, g.text().title(), f(g.text().message(), glucose), g.text().recommendation(), List.of(f(g.trigger(), glucose))));
        }

        // 5. Hypertensive crisis
        Single ht = p.hypertension();
        if (has(sbp) && sbp >= ht.threshold()) {
            alerts.add(new Alert(Type.HYPERTENSION, Severity.CRITICAL, ht.text().title(), f(ht.text().message(), sbp), ht.text().recommendation(), List.of(f(ht.trigger(), sbp))));
        }
        return alerts;
    }
}
