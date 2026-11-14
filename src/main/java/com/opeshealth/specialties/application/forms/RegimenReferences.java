package com.opeshealth.specialties.application.forms;

/** Lookup into the clinic-configured oncology regimen catalogue (runs inside the caller's tenant transaction). */
public interface RegimenReferences {
    /** No catalogue: every regimen reference is refused. */
    RegimenReferences NONE = (tenantId, regimenId) -> false;

    boolean activeExists(String tenantId, String regimenId);
}
