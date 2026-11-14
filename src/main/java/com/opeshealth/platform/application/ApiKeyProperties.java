package com.opeshealth.platform.application;

import java.util.Map;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Platform switch and PLACEHOLDER numbers for the API-key feature (owner inputs, see docs/API_PRODUCT_OWNER_INPUTS.md).
 * {@code enabled} defaults to false: with it off no key bean, filter or endpoint exists. Limits and lifetimes are not plan
 * prices or quotas; real plan values are the owner's decision.
 */
@ConfigurationProperties("opes.api-keys")
public record ApiKeyProperties(boolean enabled, Integer perKeyPerMinute, Integer perTenantPerMinute, Integer defaultTtlDays,
                               Integer maxTtlDays, Integer rotationOverlapDays, Integer maxOverlapDays, Map<String, Set<String>> productRoles) {
    public ApiKeyProperties {
        perKeyPerMinute = perKeyPerMinute == null ? 60 : perKeyPerMinute;
        perTenantPerMinute = perTenantPerMinute == null ? 600 : perTenantPerMinute;
        defaultTtlDays = defaultTtlDays == null ? 90 : defaultTtlDays;
        maxTtlDays = maxTtlDays == null ? 365 : maxTtlDays;
        rotationOverlapDays = rotationOverlapDays == null ? 7 : rotationOverlapDays;
        maxOverlapDays = maxOverlapDays == null ? 30 : maxOverlapDays;
        productRoles = productRoles == null ? Map.of() : Map.copyOf(productRoles);
        if (perKeyPerMinute < 1 || perTenantPerMinute < 1 || defaultTtlDays < 1 || maxTtlDays < defaultTtlDays || maxOverlapDays < rotationOverlapDays) {
            throw new IllegalArgumentException("invalid opes.api-keys limits");
        }
    }

    public static ApiKeyProperties defaults() { return new ApiKeyProperties(true, null, null, null, null, null, null, null); }
}
