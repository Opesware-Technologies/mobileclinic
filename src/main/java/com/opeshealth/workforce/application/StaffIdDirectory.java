package com.opeshealth.workforce.application;

import java.util.Optional;

/**
 * Port for the native-auth broker: resolves a staff ID typed at login (e.g. {@code PHARM-000123}) to the Keycloak subject and tenant it belongs to. Runs BEFORE a tenant is
 * known; the implementation reads only through a narrow RLS lookup policy (V60580). Empty when the staff ID is unknown, not linked to a login, offboarded, or ambiguous
 * (the same staff ID issued in two tenants: the broker must then ask for the clinic). Never reveals anything else about the person.
 */
public interface StaffIdDirectory {
    record StaffLogin(String tenantId, String staffId, String keycloakSubject) {}

    Optional<StaffLogin> resolve(String staffId);

    /** Normalises user input: trims and upper-cases; null when it cannot be a staff ID. */
    static String normalise(String raw) {
        if (raw == null) return null;
        String s = raw.trim().toUpperCase(java.util.Locale.ROOT);
        return s.matches("^[A-Z]{2,6}-[0-9]{6,12}$") ? s : null;
    }
}
