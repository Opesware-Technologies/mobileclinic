package com.opeshealth.patient_access.application;

import com.opeshealth.patient_access.domain.GatewayNode;
import com.opeshealth.patient_access.domain.InteropTestRun;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Port. Runs inside a tenant-scoped transaction (RLS binds the tenant). Test runs are insert-only. */
public interface GatewayRepository {
    void insertNode(String tenantId, String id, GatewayNode n, String actor, Instant at);

    Optional<GatewayNode> findNode(String tenantId, String id);

    List<GatewayNode> listNodes(String tenantId, int limit);

    /** @return false when the version did not match (or the node is absent). */
    boolean updateNode(String tenantId, String id, GatewayNode n, long expectedVersion, Instant at);

    /** @return false when version mismatch/absent. Throws DataIntegrityViolationException when runs reference the node. */
    boolean deleteNode(String tenantId, String id, long expectedVersion);

    void insertRun(String tenantId, InteropTestRun r);

    Optional<InteropTestRun> findRun(String tenantId, String id);

    List<InteropTestRun> listRuns(String tenantId, String nodeId, int limit);

    record Match(String patientId, String facilityId, String clinicNumber, String fullName, String nationalHealthId, String phone) {}

    /** Unarchived local patients matching by the existing duplicate rule (national health id or phone). */
    List<Match> findMatches(String tenantId, java.util.Set<String> facilityScope, String nationalHealthId, String phone, int limit);
}
