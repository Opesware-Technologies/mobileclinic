package com.opeshealth.workforce.application;

import com.opeshealth.workforce.application.WorkforceRepository.Page;
import com.opeshealth.workforce.domain.Credentials.Credential;
import com.opeshealth.workforce.domain.Credentials.Status;
import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;

/** Port; runs inside the service's tenant-scoped transaction. */
public interface CredentialRepository {
    /** @throws org.springframework.dao.DuplicateKeyException when (staff, kind, number) already exists */
    void insert(String tenantId, Credential c);
    Optional<Credential> find(String tenantId, String id, boolean forUpdate);
    /** Updates status, expiry and note; false = version mismatch. */
    boolean save(String tenantId, Credential before, Credential after);
    Page<Credential> list(String tenantId, String staffId, Status status, Set<String> facilityScope, String cursor, int limit);
    /** Active credentials with an expiry date on or before {@code until}, soonest first (already expired ones included). */
    Page<Credential> expiring(String tenantId, LocalDate until, Set<String> facilityScope, String cursor, int limit);
}
