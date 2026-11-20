package com.opeshealth.workforce.application;

import java.util.Optional;

/**
 * Port for the native-auth broker: resolves a staff ID typed at login (e.g. {@code PHARM-000123}) TOGETHER WITH the clinic's tenant code to the Keycloak subject it is linked
 * to. Staff IDs are unique per tenant only, so the tenant hint is mandatory: without it nothing is resolved. Runs BEFORE a tenant is bound; the implementation calls the
 * SECURITY DEFINER function {@code workforce.staff_login_subject} (V60580), which returns only the subject. Empty when the pair is unknown, not linked to a login or
 * offboarded. Never reveals anything else about the person.
 */
public interface StaffIdDirectory {
    record StaffLogin(String tenantId, String staffId, String keycloakSubject) {}

    Optional<StaffLogin> resolve(String tenantId, String staffId);

    /** Normalises user input: case-insensitive, with or without the dash ("pharm000123" -> "PHARM-000123"); null when it cannot be a staff ID. */
    static String normalise(String raw) {
        if (raw == null) return null;
        var m = java.util.regex.Pattern.compile("^([A-Z]{2,6})-?([0-9]{6,12})$").matcher(raw.strip().toUpperCase(java.util.Locale.ROOT));
        return m.matches() ? m.group(1) + "-" + m.group(2) : null;
    }
}
