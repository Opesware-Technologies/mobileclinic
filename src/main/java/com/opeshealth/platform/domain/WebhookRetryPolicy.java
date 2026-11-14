package com.opeshealth.platform.domain;

import java.time.Duration;

/**
 * Retry schedule for one delivery cycle: delay before retry n (n = failed attempts so far) = min(base * 2^(n-1), max); after {@code maxAttempts}
 * failed attempts the delivery is dead-lettered. The numbers are configurable PLACEHOLDERS (owner decision, see docs/API_PRODUCT_OWNER_INPUTS.md).
 */
public record WebhookRetryPolicy(int maxAttempts, Duration baseDelay, Duration maxDelay) {
    public WebhookRetryPolicy {
        if (maxAttempts < 1) throw new IllegalArgumentException("maxAttempts must be >= 1");
        if (baseDelay.isNegative() || baseDelay.isZero() || maxDelay.compareTo(baseDelay) < 0) throw new IllegalArgumentException("invalid delays");
    }

    public static WebhookRetryPolicy placeholder() { return new WebhookRetryPolicy(8, Duration.ofSeconds(30), Duration.ofHours(6)); }

    public boolean exhausted(int failedAttemptsInCycle) { return failedAttemptsInCycle >= maxAttempts; }

    public Duration delayAfterFailure(int failedAttemptsInCycle) {
        long shift = Math.min(Math.max(failedAttemptsInCycle - 1, 0), 40);
        Duration d = baseDelay.multipliedBy(1L << shift);
        return d.compareTo(maxDelay) > 0 || d.isNegative() ? maxDelay : d;
    }
}
