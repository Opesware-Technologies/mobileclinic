package com.opeshealth.hospital_operations.application;

import com.opeshealth.hospital_operations.domain.FacilityAccount.Profile;
import java.util.Optional;

/** Persistence port of the facility account profile (one row per tenant, RLS-scoped). */
public interface FacilityAccountRepository {
    Optional<Profile> find(String tenantId);

    void insert(String tenantId, Profile p);

    /** Compare-and-set on the version; false when another writer got there first. */
    boolean update(String tenantId, Profile p, long expectedVersion);
}
