package com.opeshealth.hospital_operations.application;

import com.opeshealth.hospital_operations.application.OperationsRepository.Page;
import com.opeshealth.hospital_operations.domain.Emergency.*;
import java.util.Optional;
import java.util.Set;

/** Port for emergency broadcasts; every method runs inside the service's tenant-scoped transaction. */
public interface EmergencyRepository {
    /** Inserts the broadcast with its acknowledgements and checklist. */
    void insert(String tenantId, Broadcast b);
    Optional<Broadcast> find(String tenantId, String id, boolean forUpdate);
    /** Optimistic save: bumps the version; persists status/resolution, NEW acknowledgements and changed checklist items. False = version mismatch. */
    boolean save(String tenantId, Broadcast before, Broadcast after);
    Page<Broadcast> list(String tenantId, Status status, Code code, Set<String> facilityScope, String cursor, int limit);
}
