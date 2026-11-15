package com.opeshealth.modules_c.application;

import com.opeshealth.modules_c.domain.ModulesC.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface ModulesCRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    void insert(String tenant, ModuleRecord r);

    Optional<ModuleRecord> find(String tenant, String module, String id, boolean lock);

    /** Optimistic update: false when the stored version is not {@code before.version()}. */
    boolean save(String tenant, ModuleRecord before, ModuleRecord after);

    Page<ModuleRecord> list(String tenant, String module, String formKey, String status, Set<String> facilityScope, String cursor, int limit);

    List<Count> counts(String tenant, String module, Set<String> facilityScope);

    boolean catalogueExists(String tenant, String module, String catalogueKey, String code);

    void insertCatalogue(String tenant, CatalogueEntry e);

    Optional<CatalogueEntry> findCatalogue(String tenant, String module, String id);

    Page<CatalogueEntry> catalogue(String tenant, String module, String catalogueKey, String cursor, int limit);
}
