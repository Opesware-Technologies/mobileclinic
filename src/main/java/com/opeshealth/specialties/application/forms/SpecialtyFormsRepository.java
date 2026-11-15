package com.opeshealth.specialties.application.forms;

import com.opeshealth.specialties.application.SpecialtiesRepository.Page;
import com.opeshealth.specialties.domain.forms.SpecialtyForms.FormRecord;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every call runs inside the service's tenant-scoped transaction (RLS binds the tenant). */
public interface SpecialtyFormsRepository {
    record TypeCount(String formType, long count) {}
    record Activity(List<TypeCount> byFormType, long distinctPatients) {}

    void insert(SpecialtyModule m, String tenantId, FormRecord r);
    /** Optimistic update: true when the stored version was {@code expectedVersion}. */
    boolean update(SpecialtyModule m, String tenantId, FormRecord r, long expectedVersion);
    Optional<FormRecord> find(SpecialtyModule m, String tenantId, String id);
    Page<FormRecord> list(SpecialtyModule m, String tenantId, String patientId, String formType, Set<String> facilityScope, String cursor, int limit);
    Activity activity(SpecialtyModule m, String tenantId, Instant from, Instant to, Set<String> facilityScope);
}
