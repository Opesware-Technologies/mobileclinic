package com.opeshealth.outpatient_clinical.application.flow;

import com.opeshealth.outpatient_clinical.domain.flow.Referral;
import com.opeshealth.outpatient_clinical.domain.flow.SchedulingCatalogue.ExternalPhysician;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface ReferralRepository {
    record Filter(String patientId, Referral.Status status) {}
    record Page<T>(List<T> items, String nextCursor) {}

    void insertPhysician(String tenantId, ExternalPhysician p);
    Optional<ExternalPhysician> findPhysician(String tenantId, String id);
    boolean updatePhysician(String tenantId, ExternalPhysician p, long expected);
    Page<ExternalPhysician> physicians(String tenantId, String namePrefix, boolean activeOnly, String cursor, int limit);

    void insert(String tenantId, Referral r, Referral.Event first);
    Optional<Referral> find(String tenantId, String id);   // with history
    boolean update(String tenantId, Referral r, long expected, Referral.Event event);
    Page<Referral> page(String tenantId, Filter f, Set<String> facilityScope, String cursor, int limit);
    /** Referrals not yet closed, oldest first. */
    List<Referral> open(String tenantId, Set<String> facilityScope, int limit);
}
