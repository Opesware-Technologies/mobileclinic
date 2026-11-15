package com.opeshealth.specialties.application.clinicforms;

import com.opeshealth.specialties.application.SpecialtiesRepository.Page;
import com.opeshealth.specialties.domain.clinicforms.ClinicForm;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Persistence port of one clinic-forms table (the table name comes from the module's {@link ClinicFormSpec}). */
public interface ClinicFormRepository {
    void insert(String table, String tenantId, ClinicForm f);

    /** Optimistic update of notes/answers; false when the expected version did not match. */
    boolean update(String table, String tenantId, ClinicForm f, long expectedVersion);

    Optional<ClinicForm> find(String table, String tenantId, String id);

    Page<ClinicForm> list(String table, String tenantId, String patientId, String formType, Set<String> hiddenTypes, Set<String> facilityScope, String cursor, int limit);

    /** Number of records per form type created in [from, to). */
    Map<String, Long> countByType(String table, String tenantId, Set<String> facilityScope, Instant from, Instant to);
}
