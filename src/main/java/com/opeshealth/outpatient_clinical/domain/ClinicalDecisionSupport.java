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

    public static List<Alert> evaluate(Vitals v, int age) {
        List<Alert> alerts = new ArrayList<>();
        Double sbp = v.systolicBp(), hr = v.heartRate(), temp = v.temperatureC(), rr = v.respiratoryRate(), glucose = v.bloodGlucoseMgDl(), spo2 = v.spO2Percent();

        // 1. Sepsis (SIRS / qSOFA)
        List<String> sepsis = new ArrayList<>();
        if (has(temp) && (temp > 38.3 || temp < 36)) sepsis.add("Abnormal Temp: " + str(temp) + "°C");
        if (has(hr) && hr > 90) sepsis.add("Tachycardia: " + str(hr) + " bpm");
        if (has(rr) && rr > 20) sepsis.add("Tachypnea: " + str(rr) + " bpm");
        if (has(sbp) && sbp <= 100) sepsis.add("Low SBP: " + str(sbp) + " mmHg");
        if (sepsis.size() >= 3 || (has(sbp) && sbp <= 100 && has(rr) && rr >= 22)) {
            alerts.add(new Alert(Type.SEPSIS, Severity.CRITICAL, "Sepsis Risk Detected",
                    "Patient meets 3+ SIRS criteria or qSOFA positive (Low BP + High RR). High risk of systemic infection.",
                    "Immediate clinician review. Start IV fluids and broad-spectrum antibiotics per MINSANTE protocol. Consider urgent transfer.", List.copyOf(sepsis)));
        }

        // 2. Severe dehydration / shock
        List<String> dehydration = new ArrayList<>();
        if (age < 15) {
            if (has(hr) && ((age < 5 && hr > 140) || (age >= 5 && hr > 120))) dehydration.add("Marked Tachycardia: " + str(hr) + " bpm");
            int hypotensionThreshold = 70 + 2 * age;
            if (has(sbp) && sbp < hypotensionThreshold) dehydration.add("Pediatric Hypotension: " + str(sbp) + " mmHg (<" + hypotensionThreshold + ")");
        } else {
            if (has(hr) && hr > 110) dehydration.add("High HR: " + str(hr) + " bpm");
            if (has(sbp) && sbp < 90) dehydration.add("Low SBP: " + str(sbp) + " mmHg");
        }
        if (dehydration.size() >= 2) {
            alerts.add(new Alert(Type.DEHYDRATION, Severity.CRITICAL, "Severe Dehydration / Shock",
                    "Physiological signs indicate potential hypovolemic shock or severe fluid loss.",
                    "Assess skin turgor and capillary refill. Initiate IV rehydration (Normal Saline/Ringer's) immediately.", List.copyOf(dehydration)));
        }

        // 3. Hypoxia
        if (has(spo2) && spo2 < 90) {
            alerts.add(new Alert(Type.HYPOXIA, Severity.CRITICAL, "Critical Hypoxia Detected", "Oxygen saturation is critically low (" + str(spo2) + "%).",
                    "Administer high-flow oxygen immediately. Monitor respiratory effort and airway patency.", List.of("SpO2: " + str(spo2) + "%")));
        } else if (has(spo2) && spo2 < 94) {
            alerts.add(new Alert(Type.HYPOXIA, Severity.WARNING, "Moderate Hypoxia", "Oxygen saturation is below normal (" + str(spo2) + "%).",
                    "Monitor SpO2 closely. Position patient for optimal ventilation.", List.of("SpO2: " + str(spo2) + "%")));
        }

        // 4. Hyperglycemic crisis
        if (has(glucose) && glucose > 300) {
            alerts.add(new Alert(Type.HYPERGLYCEMIA, Severity.CRITICAL, "Hyperglycemic Crisis (Potential DKA)", "Blood glucose is critically high (" + str(glucose) + " mg/dL).",
                    "Check for ketones if available. Assess for Kussmaul breathing. Hydrate and consult for insulin therapy.", List.of("Glucose: " + str(glucose) + " mg/dL")));
        }

        // 5. Hypertensive crisis
        if (has(sbp) && sbp >= 180) {
            alerts.add(new Alert(Type.HYPERTENSION, Severity.CRITICAL, "Hypertensive Crisis", "SBP is critically high (" + str(sbp) + " mmHg); risk of end-organ damage.",
                    "Immediate bed rest. Assess for headache or vision changes. Controlled BP reduction required.", List.of("SBP: " + str(sbp) + " mmHg")));
        }
        return alerts;
    }
}
