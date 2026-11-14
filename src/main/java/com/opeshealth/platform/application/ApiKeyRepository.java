package com.opeshealth.platform.application;

import com.opeshealth.platform.application.ApiKeyModels.*;
import com.opeshealth.platform.domain.ApiProducts.Access;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Port. Except {@link #findKeyByPrefix}, every method must be called inside a tenant-bound transaction (RLS). */
public interface ApiKeyRepository {
    /** Authentication lookup before the tenant is known; opens its own transaction and uses the prefix-lookup RLS policy. */
    Optional<KeyRow> findKeyByPrefix(String prefix);

    Optional<Client> client(String tenantId, String clientId);
    List<Client> clients(String tenantId, String afterId, int limit);
    void insertClient(Client client);
    void revokeClient(String tenantId, String clientId, String actor, Instant now);

    Optional<KeyRow> key(String tenantId, String keyId);
    List<KeyRow> keys(String tenantId, String clientId, String afterId, int limit);
    Map<String, Access> scopes(String tenantId, String keyId);
    /** @throws org.springframework.dao.DuplicateKeyException when the prefix is already taken. */
    void insertKey(KeyRow key, Map<String, Access> scopes);
    void revokeKey(String tenantId, String keyId, String actor, Instant now);
    /** Shortens expiry (never extends: enforced by a trigger) and records the successor. */
    void expireKeyAt(String tenantId, String keyId, Instant at, String rotatedTo);
    /** Revokes every still-active key of a client. */
    void revokeKeysOfClient(String tenantId, String clientId, String actor, Instant now);

    void insertUsage(UsageEvent event);
    UsagePage usage(String tenantId, Instant from, Instant to, String productId, String keyId, String cursor, int limit);

    void audit(String tenantId, String actor, String action, String entityType, String entityId, Instant at);
}
