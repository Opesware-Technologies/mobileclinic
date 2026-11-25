package com.opeshealth.workforce.infrastructure;

import com.opeshealth.platform.application.nativeauth.StaffIdResolver;
import com.opeshealth.workforce.application.StaffIdDirectory;
import java.util.Optional;

/** Lets native in-app sign-in resolve a staff ID (e.g. PHARM-000123) to the linked Keycloak login subject. */
public class StaffIdSignInAdapter implements StaffIdResolver {
    private final StaffIdDirectory directory;

    public StaffIdSignInAdapter(StaffIdDirectory directory) {
        this.directory = directory;
    }

    @Override
    public Optional<String> subjectFor(String tenantId, String staffId) {
        if (tenantId == null || tenantId.isBlank() || staffId == null || staffId.isBlank()) return Optional.empty();
        return directory.resolve(tenantId, staffId).map(StaffIdDirectory.StaffLogin::keycloakSubject);
    }
}
