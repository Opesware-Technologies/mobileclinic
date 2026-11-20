package com.opeshealth.platform.application.push;

import java.util.List;
import java.util.Map;

/**
 * Port: delivers a push notification to Expo push tokens. The default adapter sends nothing ({@link Result#NOT_CONFIGURED}); the Expo adapter is used only
 * when {@code opes.push.expo.enabled=true}. Callers pass NO patient-identifying or clinical text: a generic message key only; the visible text comes from
 * {@link #TEXT} and the app fetches details after sign-in.
 */
public interface PushNotificationSender {
    enum Result { SENT, NOT_CONFIGURED, FAILED }

    /** invalidTokens: tokens the provider reported as no longer registered (DeviceNotRegistered); the caller removes them. */
    record Outcome(Result result, List<String> invalidTokens) {
        public static Outcome of(Result r) { return new Outcome(r, List.of()); }
    }

    Outcome send(String tenantId, List<String> pushTokens, String messageKey);

    /** Generic, PHI-free visible text per message key (English; the app localises in-app). Unknown keys fall back to a neutral text. */
    Map<String, String> TEXT = Map.of(
            "result.critical_available", "You have a new critical result",
            "result.available", "You have a new result",
            "imaging.result_available", "You have a new imaging result",
            "medication.dose_overdue", "A medication dose is overdue",
            "medication.offline_write_refused", "An offline medication record needs review",
            "referral.received", "You have a new referral",
            "task.assigned", "You have a new task",
            "payroll.submitted", "A payroll item is waiting for approval",
            "staff.license_expiring", "A staff licence is due to expire");

    static String text(String messageKey) { return TEXT.getOrDefault(messageKey, "You have a new notification"); }
}
