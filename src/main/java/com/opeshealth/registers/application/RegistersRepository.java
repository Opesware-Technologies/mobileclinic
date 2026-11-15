package com.opeshealth.registers.application;

import com.opeshealth.registers.domain.Registers.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface RegistersRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    void insert(String tenant, RegisterRecord r);

    Optional<RegisterRecord> find(String tenant, String module, String id, boolean lock);

    /** Optimistic update: false when the stored version is not {@code before.version()}. */
    boolean save(String tenant, RegisterRecord before, RegisterRecord after);

    Page<RegisterRecord> list(String tenant, String module, String formKey, String status, Set<String> facilityScope, String cursor, int limit);

    List<Count> counts(String tenant, String module, Set<String> facilityScope);

    boolean catalogueExists(String tenant, String module, String catalogueKey, String code);

    void insertCatalogue(String tenant, CatalogueEntry e);

    Optional<CatalogueEntry> findCatalogue(String tenant, String module, String id);

    Page<CatalogueEntry> catalogue(String tenant, String module, String catalogueKey, String cursor, int limit);
}
