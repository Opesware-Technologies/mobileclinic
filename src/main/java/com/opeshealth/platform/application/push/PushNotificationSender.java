package com.opeshealth.platform.application.push;

import java.util.List;

/**
 * Port: delivers a push notification to Expo push tokens. The default adapter sends nothing ({@link Result#NOT_CONFIGURED}); a real Expo adapter is an owner
 * decision (provider account, data-processing terms). Callers must pass NO patient-identifying or clinical text: a generic message key only (the app fetches
 * the detail after sign-in).
 */
public interface PushNotificationSender {
    enum Result { SENT, NOT_CONFIGURED, FAILED }

    Result send(String tenantId, List<String> pushTokens, String messageKey);
}
