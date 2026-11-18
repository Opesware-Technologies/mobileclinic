package com.opeshealth.patient_engagement.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * Notification delivery engine rules (module 92, D440-D443). NOT in the TypeScript: the offline engine logged every dispatch as 'delivered' without sending anything
 * (D41). The retry policy numbers are CONFIGURABLE PLACEHOLDERS (docs/CLINICAL_REVIEW_TODO.md), not clinical or product decisions.
 *
 * DELIVERED is set ONLY by a provider delivery receipt, through one of two entry points that write the same columns (status, receipt_at, receipt_by; V37800): the admin receipt API
 * ({@code DeliveryService.receipt}, D1480) and the signed provider webhook ({@code DeliveryReceiptService}, actor {@code system:message-provider}); the send path can never produce it ({@link #apply} has no such branch).
 *
 * Fail closed: the engine can only reach 'sent' through a provider adapter that returned {@link Accepted} with a provider reference, and never reaches 'delivered' by itself
 * (a delivery receipt would have to come from a provider, none exists).
 */
public final class Delivery {
    private Delivery() {}

    public enum Status { QUEUED, SENT, FAILED, DELIVERED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    /** What a provider adapter answers for one send attempt. */
    public sealed interface Outcome permits Accepted, Transient, Permanent {}
    /** The provider took the message; {@code providerRef} identifies it at the provider (required). */
    public record Accepted(String providerRef) implements Outcome {
        public Accepted { if (providerRef == null || providerRef.isBlank()) throw new IllegalArgumentException("a provider reference is required to record a message as sent"); }
    }
    /** Worth retrying (timeout, 5xx, rate limit). {@code code} is a short machine code, never message content. */
    public record Transient(String code) implements Outcome {}
    /** Retrying cannot help (invalid number, opted out, rejected). */
    public record Permanent(String code) implements Outcome {}

    /** Retry policy. Placeholders: maxAttempts 5, base delay 60 s, cap 1 h (properties opes.notifications.retry.*). */
    public record Policy(int maxAttempts, Duration baseDelay, Duration maxDelay) {
        public Policy {
            if (maxAttempts < 1 || maxAttempts > 20) throw new IllegalArgumentException("maxAttempts must be 1..20");
            if (baseDelay == null || baseDelay.isNegative() || baseDelay.isZero()) throw new IllegalArgumentException("baseDelay must be positive");
            if (maxDelay == null || maxDelay.compareTo(baseDelay) < 0) throw new IllegalArgumentException("maxDelay must be >= baseDelay");
        }

        public static Policy placeholder() { return new Policy(5, Duration.ofSeconds(60), Duration.ofHours(1)); }

        /** Exponential backoff after {@code attempts} failed attempts (1 -> base, 2 -> 2*base, ...), capped at maxDelay. Deterministic (no jitter). */
        public Duration backoff(int attempts) {
            if (attempts < 1) throw new IllegalArgumentException("attempts must be >= 1");
            Duration d = baseDelay;
            for (int i = 1; i < attempts; i++) {
                d = d.multipliedBy(2);
                if (d.compareTo(maxDelay) >= 0) return maxDelay;
            }
            return d.compareTo(maxDelay) > 0 ? maxDelay : d;
        }
    }

    public record State(String logId, Status status, int attempts, Instant scheduledFor, Instant nextAttemptAt, String lastError, String providerRef, Instant createdAt, Instant updatedAt, Instant receiptAt) {}

    /** What a provider's delivery receipt reports for a message that was handed over (sent). */
    public enum ReceiptOutcome { DELIVERED, FAILED;
        public String db() { return name().toLowerCase(); }
        public static ReceiptOutcome fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    /** Result of applying one attempt outcome to a delivery. */
    public record Next(Status status, int attempts, Instant nextAttemptAt, String lastError, String providerRef) {}

    private static String code(String c) {
        if (c == null || c.isBlank()) return "unspecified";
        String t = c.trim();
        return t.length() > 100 ? t.substring(0, 100) : t;
    }

    /** Applies an outcome after attempt number {@code attemptsBefore + 1}. */
    public static Next apply(Policy policy, int attemptsBefore, Outcome outcome, Instant now, Instant currentNext) {
        int attempts = attemptsBefore + 1;
        return switch (outcome) {
            case Accepted a -> new Next(Status.SENT, attempts, currentNext, null, a.providerRef());
            case Permanent p -> new Next(Status.FAILED, attempts, currentNext, code(p.code()), null);
            case Transient t -> attempts >= policy.maxAttempts()
                    ? new Next(Status.FAILED, attempts, currentNext, "retries_exhausted:" + code(t.code()), null)
                    : new Next(Status.QUEUED, attempts, now.plus(policy.backoff(attempts)), code(t.code()), null);
        };
    }
}
