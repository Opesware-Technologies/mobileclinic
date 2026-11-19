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
    /** S-11: the account's ACTIVE link to the patient that is not past valid_until at {@code now}. */
    Optional<PortalLink> findUsable(String tenantId, String accountId, String patientId, Instant now);
    /** S-11: revokes with a reason ('admin' | 'patient'). */
    boolean revoke(String tenantId, String id, String by, Instant at, String reason);
    /** Ids of the patients with a USABLE link (active, not expired) to the account. */
    List<String> usablePatientIds(String tenantId, String accountId, Instant now);
    /** Every link (any status) on a patient, newest first, bounded. */
    List<PortalLink> forPatient(String tenantId, String patientId, int limit);
    /** Tenant age of majority (portal_policy), when configured. */
    Optional<Integer> ageOfMajority(String tenantId);
    void setAgeOfMajority(String tenantId, int age, String by, Instant at);
}
