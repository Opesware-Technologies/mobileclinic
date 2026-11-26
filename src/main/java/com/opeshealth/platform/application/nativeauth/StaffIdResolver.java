package com.opeshealth.platform.application.nativeauth;

import java.util.Optional;

/**
 * Optional port: staff ID (normalised {@code PREFIX-000123}) to the Keycloak subject. The workforce module (feat/staff-id-profile, StaffIdDirectory)
 * may provide an adapter bean; platform must not depend on workforce, so the adapter implements THIS interface. Without a bean the broker searches the
 * Keycloak user attribute {@code staffId}. Empty for unknown, inactive or ambiguous (same ID in two tenants) staff IDs.
 */
public interface StaffIdResolver {
    /** Staff IDs are unique per tenant only: {@code tenantId} (the clinic code typed at sign-in) is mandatory; empty without it. */
    Optional<String> subjectFor(String tenantId, String staffId);
}
