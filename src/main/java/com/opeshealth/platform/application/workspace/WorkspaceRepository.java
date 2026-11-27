package com.opeshealth.platform.application.workspace;

import com.opeshealth.platform.domain.Workspaces;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Port over platform.facilities (workspace columns) and the workspace catalogue. Every call runs inside a tenant-bound transaction (RLS isolates). */
public interface WorkspaceRepository {
    record Facility(String facilityId, String name, String facilityType, List<String> services, long version) {}

    Workspaces.Catalogue catalogue();
    Optional<Facility> facility(String facilityId);
    Workspaces.Override override(String facilityType);
    boolean updateServices(String facilityId, String facilityType, List<String> services, long expectedVersion, Instant now, String by);
}
