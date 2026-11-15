package com.opeshealth.platform.application.records;

import com.opeshealth.platform.domain.TenantContext;

/** Outbox writer of the owning module. */
@FunctionalInterface
public interface RecordEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson);
}
