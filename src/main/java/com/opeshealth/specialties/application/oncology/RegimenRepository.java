package com.opeshealth.specialties.application.oncology;

import com.opeshealth.specialties.application.SpecialtiesRepository.Page;
import com.opeshealth.specialties.application.forms.RegimenReferences;
import com.opeshealth.specialties.domain.oncology.Regimens.Regimen;
import java.util.Optional;

/** Port for the clinic regimen catalogue; also answers the form engine's regimen-reference check. */
public interface RegimenRepository extends RegimenReferences {
    void insert(String tenantId, Regimen r);
    boolean update(String tenantId, Regimen r, long expectedVersion);
    Optional<Regimen> find(String tenantId, String id);
    Page<Regimen> list(String tenantId, Boolean active, String cursor, int limit);
}
