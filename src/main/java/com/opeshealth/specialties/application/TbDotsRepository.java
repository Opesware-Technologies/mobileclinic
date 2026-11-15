package com.opeshealth.specialties.application;

import com.opeshealth.specialties.application.SpecialtiesRepository.Page;
import com.opeshealth.specialties.domain.TbDots;
import java.util.Optional;
import java.util.Set;

/** Port for TB DOTS enrolments; runs inside the service's tenant-scoped transaction. */
public interface TbDotsRepository {
    void insert(String tenantId, TbDots.Record r);
    Optional<TbDots.Record> find(String tenantId, String id);
    Page<TbDots.Record> list(String tenantId, String patientId, TbDots.Status status, Set<String> facilityScope, String cursor, int limit);
}
