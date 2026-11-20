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
    Map<String, String> TEXT = Map.ofEntries(
            Map.entry("result.critical_available", "You have a new critical result"),
            Map.entry("result.available", "You have a new result"),
            Map.entry("imaging.result_available", "You have a new imaging result"),
            Map.entry("medication.dose_overdue", "A medication dose is overdue"),
            Map.entry("medication.offline_write_refused", "An offline medication record needs review"),
            Map.entry("referral.received", "You have a new referral"),
            Map.entry("task.assigned", "You have a new task"),
            Map.entry("payroll.submitted", "A payroll item is waiting for approval"),
            Map.entry("message.new", "You have a new secure message"),
            Map.entry("message.urgent", "You have an urgent secure message"),
            Map.entry("message.stat", "You have a STAT secure message"),
            Map.entry("message.consult", "You have a new consult request"),
            Map.entry("message.break_glass", "Emergency access was used on a care-team conversation"),
            Map.entry("staff.license_expiring", "A staff licence is due to expire"));

    static String text(String messageKey) { return TEXT.getOrDefault(messageKey, "You have a new notification"); }
}
