package com.opeshealth.hospital_operations.application;

import java.util.Optional;

/** Read-only directory for OTHER modules: the display name of a room / service point resource only. Call inside the caller's tenant transaction (RLS). */
public class ResourceDirectory {
    private final OperationsRepository repo;

    public ResourceDirectory(OperationsRepository repo) { this.repo = repo; }

    public Optional<String> nameJoined(String tenantId, String resourceId) {
        if (resourceId == null || resourceId.isBlank()) return Optional.empty();
        return repo.findResource(tenantId, resourceId, false).map(r -> r.name());
    }
}
