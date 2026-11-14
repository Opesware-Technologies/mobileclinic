package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.ApiProducts.Access;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Value types of the API key feature. None of them ever carries a key secret except {@link IssuedKey}, which redacts it in toString. */
public final class ApiKeyModels {
    private ApiKeyModels() {}

    public record Client(String tenantId, String clientId, String name, String status, Set<String> facilityIds,
                         Integer rateLimitPerMinute, String createdBy, Instant createdAt, Instant revokedAt) {
        public boolean active() { return "active".equals(status); }
    }

    /** Stored key row; the hash is excluded from toString. */
    public record KeyRow(String tenantId, String keyId, String clientId, String prefix, String secretHash, String createdBy,
                         Instant createdAt, Instant expiresAt, Instant revokedAt, String rotatedTo) {
        public boolean revoked() { return revokedAt != null; }
        public boolean expired(Instant now) { return !expiresAt.isAfter(now); }
        public String status(Instant now) { return revoked() ? "revoked" : expired(now) ? "expired" : "active"; }
        @Override public String toString() { return "KeyRow[keyId=" + keyId + ", prefix=" + prefix + "]"; }
    }

    public record KeyView(KeyRow row, Map<String, Access> scopes) {}

    /** The only holder of the one-time secret. */
    public record IssuedKey(KeyView key, String apiKey) {
        @Override public String toString() { return "IssuedKey[keyId=" + key.row().keyId() + ", redacted]"; }
    }

    public record UsageEvent(String eventId, String tenantId, String keyId, String clientId, String productId, String method,
                             int status, String outcome, Instant occurredAt) {}

    public record UsageRow(String day, String keyId, String productId, long calls, long errors, long rateLimited) {}

    public record UsagePage(List<UsageRow> items, String nextCursor) {}

    /** Result of a successful authentication; carries no secret. */
    public record AuthenticatedKey(String tenantId, String keyId, String clientId, Set<String> facilityIds,
                                   Map<String, Access> scopes, Integer clientRateLimit) {}
}
