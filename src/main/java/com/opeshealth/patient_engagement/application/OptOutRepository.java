package com.opeshealth.patient_engagement.application;

import com.opeshealth.patient_engagement.application.EngagementRepository.Page;
import com.opeshealth.patient_engagement.domain.ContactOptOut;
import com.opeshealth.patient_engagement.domain.Engagement.Channel;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction. */
public interface OptOutRepository {
    void insert(String tenantId, ContactOptOut o);
    Optional<ContactOptOut> find(String tenantId, String id);
    Optional<ContactOptOut> findActive(String tenantId, String patientId, Channel channel);
    boolean revoke(String tenantId, String id, String by, Instant at);
    Page<ContactOptOut> list(String tenantId, String patientId, Boolean active, Set<String> facilityScope, String cursor, int limit);
}
