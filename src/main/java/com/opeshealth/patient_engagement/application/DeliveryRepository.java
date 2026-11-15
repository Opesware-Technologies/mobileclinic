package com.opeshealth.patient_engagement.application;

import com.opeshealth.patient_engagement.domain.Delivery.*;
import com.opeshealth.patient_engagement.domain.Engagement.Channel;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Port; every method runs inside the service's tenant-scoped transaction (RLS binds the tenant). */
public interface DeliveryRepository {
    record Due(String logId, String facilityId, Channel channel, String phone, String message, String templateCode, int attempts, Instant nextAttemptAt) {}

    void insert(String tenantId, String logId, Instant scheduledFor, Instant now);
    /** Creates the delivery row for every queued dispatch that has none (dispatches made before the engine existed); returns how many. */
    int enqueueMissing(String tenantId, Instant now);
    /** Queued deliveries due at {@code now}, oldest first, locked (SKIP LOCKED) so two runners never take the same one. */
    List<Due> due(String tenantId, Instant now, int limit);
    void save(String tenantId, String logId, Next next, Instant now);
    Optional<State> find(String tenantId, String logId);
    /** Applies a receipt to a SENT delivery (status delivered/failed, receipt time and actor); mirrors the status to the dispatch log. */
    void saveReceipt(String tenantId, String logId, Status status, String reason, Instant now, String actor);
}
