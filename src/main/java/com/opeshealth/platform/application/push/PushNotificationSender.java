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
            Map.entry("access.break_glass_opened", "An admin opened break-glass access to a patient record"),
            // staff self-service on the roster (generic, no names or places)
            Map.entry("shift.reminder", "You have an upcoming shift"),
            Map.entry("shift.assigned", "A shift was added to your roster"),
            Map.entry("shift.changed", "One of your shifts changed"),
            Map.entry("shift.cancelled", "One of your shifts was cancelled"),
            Map.entry("shift.clock_in_reminder", "Your shift has started: remember to clock in"),
            Map.entry("shift.swap_requested", "A colleague asked you to swap or cover a shift"),
            Map.entry("shift.swap_accepted", "A shift swap is waiting for approval"),
            Map.entry("shift.swap_declined", "Your shift swap request was declined"),
            Map.entry("shift.swap_approved", "A shift swap was approved"),
            Map.entry("shift.swap_rejected", "A shift swap was not approved"),
            Map.entry("time_off.requested", "A time-off request is waiting for approval"),
            Map.entry("time_off.approved", "Your time-off request was approved"),
            Map.entry("time_off.rejected", "Your time-off request was not approved"),
            Map.entry("staff.license_expiring", "A staff licence is due to expire"));

    static String text(String messageKey) { return TEXT.getOrDefault(messageKey, "You have a new notification"); }

    /** Android notification channel for a key: roster keys use the "shifts" channel (sound, high importance; the app creates it at start), others "default". */
    static String channel(String messageKey) {
        return messageKey != null && (messageKey.startsWith("shift.") || messageKey.startsWith("time_off.")) ? "shifts" : "default";
    }
}
