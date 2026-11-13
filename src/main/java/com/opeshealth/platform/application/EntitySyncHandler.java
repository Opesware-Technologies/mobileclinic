package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;

/**
 * SPI implemented by a domain module for each offline-synced entity. {@link SyncService} has already checked idempotency (opId),
 * facility access and the per-record version; the handler applies the change to the module's own typed tables inside the SAME
 * transaction. It must validate before writing and signal a refusal with {@link SyncRejectedException} (nothing written); any other
 * exception aborts the whole batch so the client can retry. Medication entities never reach a handler on a version mismatch (review queue).
 */
public interface EntitySyncHandler {
    /** Entity name used in sync changes, e.g. {@code patient}. */
    String entity();

    void apply(TenantContext ctx, SyncService.Change change);
}
