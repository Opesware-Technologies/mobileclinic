package com.opeshealth.platform.application.achievements;

import java.util.Optional;

/** Read-only port: the display name of the caller's own organisation (tenant). Must be called inside the caller's tenant transaction (RLS). */
public interface OrganisationNames {
    Optional<String> displayName(String tenantId);
}
