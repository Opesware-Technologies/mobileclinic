package com.opeshealth.fertility_ivf.application;

import com.opeshealth.fertility_ivf.domain.FertilityIvf.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port of the fertility_ivf_assessment table. Every method takes the tenant; RLS comes from the surrounding tenant transaction. */
public interface FertilityIvfRepository {
    record Page(List<Assessment> items, String nextCursor) {}

    void insert(String tenant, Assessment a);
    Optional<Assessment> find(String tenant, String id, boolean forUpdate);
    boolean markReviewed(String tenant, Assessment next, long expectedVersion);
    Page page(String tenant, String instrument, Status status, String patientId, Set<String> facilities, String cursor, int limit);
}
