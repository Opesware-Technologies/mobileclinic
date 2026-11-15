package com.opeshealth.patient_access.application;

import com.opeshealth.patient_access.domain.PortalLink;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Port for the patient portal links. Every method runs inside the service's tenant-scoped transaction (RLS binds the tenant). */
public interface PortalRepository {
    void insert(String tenantId, PortalLink link);
    Optional<PortalLink> find(String tenantId, String id);
    Optional<PortalLink> findActive(String tenantId, String accountId, String patientId);
    /** @return false when the link was not active (already revoked). */
    boolean revoke(String tenantId, String id, String by, Instant at);
    Paged<PortalLink> list(String tenantId, String patientId, String accountId, String cursor, int limit);
    /** Ids of the patients with an ACTIVE link to the account, in link order. */
    List<String> linkedPatientIds(String tenantId, String accountId);
    boolean isLinked(String tenantId, String accountId, String patientId);
}
