package com.opeshealth.public_health.application;

import com.opeshealth.public_health.domain.Alert;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface PublicHealthRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    void insert(String tenantId, Alert a);
    Optional<Alert> find(String tenantId, String id);
    Page<Alert> list(String tenantId, Alert.Category category, Alert.Severity severity, String region, Set<String> facilityScope, String cursor, int limit);
}
