package com.opeshealth.revenue_cycle.application;

import com.opeshealth.revenue_cycle.domain.Catalogue.*;
import java.util.List;
import java.util.Optional;

/** Port for the clinic catalogues; every method runs inside the service's tenant-scoped transaction. */
public interface CatalogueRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    void insert(String tenantId, Item i);
    Optional<Item> find(String tenantId, String id, boolean forUpdate);
    Optional<Item> findByCode(String tenantId, Kind kind, String code, boolean forUpdate);
    /** First active item of the kind whose code or name equals {@code ref} (case-insensitive); code matches win over name matches. */
    Optional<Item> findActiveByRef(String tenantId, Kind kind, String ref);
    boolean save(String tenantId, Item before, Item after);
    Page<Item> list(String tenantId, Kind kind, Boolean active, String cursor, int limit);
}
