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

    /**
     * Alert severity (the alerting standard). It picks the Android channel and the iOS interruption level; it never carries clinical content.
     * EMERGENCY: emergency codes (iOS critical only when the tenant enabled it AND the build has the critical-alerts entitlement, else time-sensitive);
     * URGENT: critical results, NEWS2 escalations (iOS time-sensitive); IMPORTANT: results, tasks, referrals, messages (iOS active);
     * ROUTINE: roster and administrative items (iOS passive, no sound).
     */
    enum Severity { EMERGENCY, URGENT, IMPORTANT, ROUTINE;
        public String db() { return name().toLowerCase(); }
        public static Severity fromDb(String s) { return valueOf(s.trim().toUpperCase()); }
    }

    /**
     * Severity-aware send. {@code iosCriticalAllowed} is the TENANT switch (platform.push_alert_setting); the adapter additionally requires the build
     * entitlement from its configuration. The default delegates to the key-only send, so simple adapters (and test stubs) keep working.
     */
    default Outcome send(String tenantId, List<String> pushTokens, String messageKey, Severity severity, boolean iosCriticalAllowed) {
        return send(tenantId, pushTokens, messageKey);
    }

    /** One Android notification channel the app must create at start (id is what the server sends as channelId). */
    record AndroidChannel(String id, Severity severity, String importance, String sound, boolean bypassDnd, String nameEn, String nameFr) {}

    /**
     * The shared channel list (the app's mobile/src/push.ts must create exactly these ids; docs/ALERTING_STANDARD.md repeats it). Ids "default", "shifts",
     * "messages", "stat" and "urgent" are kept as they were; "emergency" and "important" are new. Importance names are expo-notifications AndroidImportance.
     * bypassDnd is true ONLY for emergency and only takes effect where the user granted Do Not Disturb access (verification required per facility policy).
     */
    List<AndroidChannel> ANDROID_CHANNELS = List.of(
            new AndroidChannel("emergency", Severity.EMERGENCY, "MAX", "default", true, "Emergency codes", "Codes d'urgence"),
            new AndroidChannel("stat", Severity.URGENT, "MAX", "default", false, "Critical results", "Résultats critiques"),
            new AndroidChannel("urgent", Severity.URGENT, "HIGH", "default", false, "Urgent alerts", "Alertes urgentes"),
            new AndroidChannel("important", Severity.IMPORTANT, "HIGH", "default", false, "Important", "Important"),
            new AndroidChannel("messages", Severity.IMPORTANT, "HIGH", "default", false, "Messages", "Messages"),
            new AndroidChannel("shifts", Severity.ROUTINE, "HIGH", "default", false, "Shifts", "Gardes"),
            new AndroidChannel("default", Severity.ROUTINE, "DEFAULT", null, false, "Medicabria", "Medicabria"));

    /** Severity of a generic message key (prefix rules; unknown keys are ROUTINE). */
    static Severity severity(String messageKey) {
        if (messageKey == null) return Severity.ROUTINE;
        if (messageKey.startsWith("emergency.")) return Severity.EMERGENCY;
        if (messageKey.startsWith("result.critical_") || messageKey.startsWith("news2.")) return Severity.URGENT;
        if (messageKey.startsWith("result.") || messageKey.startsWith("imaging.") || messageKey.startsWith("medication.") || messageKey.startsWith("task.")
                || messageKey.startsWith("referral.") || messageKey.startsWith("message.") || messageKey.startsWith("chat.")) return Severity.IMPORTANT;
        return Severity.ROUTINE;
    }

    /** Android channel for a key at a severity: emergency -> "emergency"; urgent -> "stat" for critical results, else "urgent"; important -> "messages" for chat keys,
     *  else "important"; routine -> "shifts" for roster keys, else "default". */
    static String channel(String messageKey, Severity severity) {
        String k = messageKey == null ? "" : messageKey;
        return switch (severity == null ? severity(k) : severity) {
            case EMERGENCY -> "emergency";
            case URGENT -> k.startsWith("result.critical_") ? "stat" : "urgent";
            case IMPORTANT -> k.startsWith("message.") || k.startsWith("chat.") ? "messages" : "important";
            case ROUTINE -> k.startsWith("shift.") || k.startsWith("time_off.") ? "shifts" : "default";
        };
    }

    /** iOS interruption level (Expo "interruptionLevel"). {@code critical} needs both the tenant switch and the build entitlement. */
    static String iosInterruptionLevel(Severity severity, boolean criticalAllowed) {
        return switch (severity) {
            case EMERGENCY -> criticalAllowed ? "critical" : "time-sensitive";
            case URGENT -> "time-sensitive";
            case IMPORTANT -> "active";
            case ROUTINE -> "passive";
        };
    }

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
            Map.entry("staff.license_expiring", "A staff licence is due to expire"),
            Map.entry("audit.chain_broken", "Audit trail verification needs attention"),
            // alerting standard (generic: never the code meaning, location, patient or result)
            Map.entry("result.critical_unacknowledged", "A critical result is waiting for acknowledgement"),
            Map.entry("result.critical_realert", "A critical result is still waiting for your acknowledgement"),
            Map.entry("result.routed_to_cover", "A result was routed to you"),
            Map.entry("news2.escalation_required", "A patient needs review (early warning)"),
            Map.entry("emergency.code_called", "Emergency code called: open the app"));

    static String text(String messageKey) { return TEXT.getOrDefault(messageKey, "You have a new notification"); }

    /** Android notification channel for a key at its default severity (see {@link #channel(String, Severity)}). */
    static String channel(String messageKey) { return channel(messageKey, severity(messageKey)); }
}
