package com.opeshealth.platform.application;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Types and ports of the outbound-webhook feature (platform kernel, 7.3). All repository calls run inside a tenant-bound transaction. */
public final class WebhookPorts {
    private WebhookPorts() {}

    public enum SubscriptionStatus { ACTIVE, PAUSED, DISABLED;
        public String db() { return name().toLowerCase(java.util.Locale.ROOT); }
        public static SubscriptionStatus fromDb(String s) { return valueOf(s.toUpperCase(java.util.Locale.ROOT)); }
    }

    public enum DeliveryStatus { PENDING, DELIVERED, RETRYING, DEAD;
        public String db() { return name().toLowerCase(java.util.Locale.ROOT); }
        public static DeliveryStatus fromDb(String s) { return valueOf(s.toUpperCase(java.util.Locale.ROOT)); }
    }

    public record Subscription(String id, String url, List<String> eventTypes, String description, SubscriptionStatus status, String secretFingerprint,
            long version, String createdBy, Instant createdAt, Instant updatedAt) {}

    /** Subscription plus its encrypted secret (never leaves the application layer). */
    public record StoredSubscription(Subscription subscription, String secretCiphertext) {}

    public record Delivery(String id, String subscriptionId, String eventId, String eventType, DeliveryStatus status, int attemptCount, int cycleAttempts,
            Instant nextAttemptAt, Integer lastStatusCode, String lastError, Instant createdAt, Instant updatedAt) {}

    public record Attempt(String id, String deliveryId, int attemptNo, Instant attemptedAt, String outcome, Integer statusCode, String error, Integer durationMs) {}

    public record EventEnvelope(String eventId, String facilityId, String aggregateType, String aggregateId, String eventType, int schemaVersion, Instant occurredAt) {}

    public record Cursor(Instant occurredAt, String eventId) {}

    public record Page<T>(List<T> items, String nextCursor) {}

    /** A delivery claimed for sending (lease taken), with what is needed to send it. */
    public record Due(Delivery delivery, StoredSubscription subscription) {}

    public interface WebhookRepository {
        void insertSubscription(String tenantId, Subscription s, String secretCiphertext);
        Optional<StoredSubscription> findSubscription(String tenantId, String id);
        Page<Subscription> listSubscriptions(String tenantId, String afterId, int limit);
        List<StoredSubscription> activeSubscriptions(String tenantId);
        boolean updateSubscription(String tenantId, String id, String url, List<String> eventTypes, String description, SubscriptionStatus status, Instant now);
        boolean replaceSecret(String tenantId, String id, String ciphertext, String fingerprint, Instant now);

        void ensureCursor(String tenantId, Instant startAt);
        Optional<Cursor> cursor(String tenantId);
        void setCursor(String tenantId, Cursor cursor);
        /** Outbox events (all types) strictly after the cursor and not newer than {@code notAfter}, in (occurred_at, event_id) order. */
        List<EventEnvelope> eventsAfter(String tenantId, Cursor after, Instant notAfter, int limit);
        Optional<EventEnvelope> event(String tenantId, String eventId);

        /** @return true when a new delivery row was created (idempotent per subscription + event). */
        boolean insertDelivery(String tenantId, String id, String subscriptionId, EventEnvelope e, Instant now);
        List<Due> claimDue(String tenantId, Instant now, int limit, Instant leaseUntil);
        void recordAttempt(String tenantId, String deliveryId, int attemptNo, Instant at, String outcome, Integer statusCode, String error, Integer durationMs);
        void updateDelivery(String tenantId, String deliveryId, DeliveryStatus status, int attemptCount, int cycleAttempts, Instant nextAttemptAt,
                Integer lastStatusCode, String lastError, Instant now);

        Page<Delivery> listDeliveries(String tenantId, String subscriptionId, DeliveryStatus status, String cursor, int limit);
        Optional<Delivery> findDelivery(String tenantId, String id);
        List<Attempt> attempts(String tenantId, String deliveryId);
        /** Requeues a finished delivery for a fresh cycle; false when it is not in a requeueable state. */
        boolean requeue(String tenantId, String deliveryId, Instant now);
    }

    /** Outbound HTTP port; the real adapter is {@code JdkWebhookHttpClient}, tests inject a fake (no network). */
    public interface WebhookHttpClient {
        record Response(int statusCode) {}

        /** @throws TransportException on I/O failure, timeout or a target that fails the address policy. */
        Response post(URI url, Map<String, String> headers, String body, java.time.Duration timeout);
    }

    public static class TransportException extends RuntimeException {
        public TransportException(String message) { super(message); }
    }

    /** Encrypts the per-subscription signing secret at rest (key from configuration, never stored with the data). */
    public interface SecretCipher {
        String encrypt(String clear);
        String decrypt(String stored);
    }

    /** Tenants the background worker serves (control-plane list; RLS means the worker cannot discover tenants itself). */
    public interface TenantDirectory {
        List<String> tenantIds();
    }
}
