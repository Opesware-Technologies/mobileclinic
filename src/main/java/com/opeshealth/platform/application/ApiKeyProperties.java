package com.opeshealth.platform.application;

import java.util.Map;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Platform switch; the numbers are editable configuration (opes.api-keys.* in application.yml, labelled placeholders) for the API-key feature (owner inputs, see docs/API_PRODUCT_OWNER_INPUTS.md).
 * {@code enabled} defaults to false: with it off no key bean, filter or endpoint exists. Limits and lifetimes are not plan
 * prices or quotas; real plan values are the owner's decision.
 */
@ConfigurationProperties("opes.api-keys")
public record ApiKeyProperties(boolean enabled, Integer perKeyPerMinute, Integer perTenantPerMinute, Integer defaultTtlDays,
                               Integer maxTtlDays, Integer rotationOverlapDays, Integer maxOverlapDays, Map<String, Set<String>> productRoles) {
    public ApiKeyProperties {
        for (Integer v : new Integer[] {perKeyPerMinute, perTenantPerMinute, defaultTtlDays, maxTtlDays, rotationOverlapDays, maxOverlapDays})
            if (v == null) throw new IllegalArgumentException("opes.api-keys limits come from configuration (application.yml), none is compiled in");
        productRoles = productRoles == null ? Map.of() : Map.copyOf(productRoles);
        if (perKeyPerMinute < 1 || perTenantPerMinute < 1 || defaultTtlDays < 1 || maxTtlDays < defaultTtlDays || maxOverlapDays < rotationOverlapDays) {
            throw new IllegalArgumentException("invalid opes.api-keys limits");
        }
    }

    /** TEST FIXTURE ONLY: the labelled starting values of application.yml, so unit tests need no Spring context. Production reads opes.api-keys.* . */
    public static ApiKeyProperties defaults() { return new ApiKeyProperties(true, 60, 600, 90, 365, 7, 30, null); }
}
