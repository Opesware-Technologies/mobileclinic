package com.opeshealth.occupational_health.application;

import com.opeshealth.occupational_health.domain.OccupationalHealth.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port of the occupational_health_assessment table. Every method takes the tenant; RLS comes from the surrounding tenant transaction. */
public interface OccupationalHealthRepository {
    record Page(List<Assessment> items, String nextCursor) {}

    void insert(String tenant, Assessment a);
    Optional<Assessment> find(String tenant, String id, boolean forUpdate);
    boolean markReviewed(String tenant, Assessment next, long expectedVersion);
    Page page(String tenant, String instrument, Status status, String patientId, Set<String> facilities, String cursor, int limit);
}
