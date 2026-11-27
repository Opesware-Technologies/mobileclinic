package com.opeshealth.platform.application.handoff;

import com.opeshealth.platform.domain.TenantContext;
import java.util.Optional;

/**
 * Port: resolves a handed-off clinical resource to its facility so the platform can check access when a transfer is sent AND again when it is accepted.
 * Implemented by the clinical module that owns the resource (outpatient_clinical: encounter / treatment drafts, recorded encounters, progress notes).
 * Runs inside the caller's tenant transaction. Without an implementation every resource reads as absent (fail closed).
 */
public interface HandoffResources {
    /** @param ownerActor the user a draft belongs to; null for a shared record (recorded encounter, progress note) */
    record Resolved(String facilityId, String ownerActor) {}

    Optional<Resolved> resolve(TenantContext ctx, String type, String id);

    HandoffResources NONE = (ctx, type, id) -> Optional.empty();
}
