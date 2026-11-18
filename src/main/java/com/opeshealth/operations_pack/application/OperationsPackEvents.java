package com.opeshealth.operations_pack.application;

import com.opeshealth.platform.domain.TenantContext;

/** Outbox port: events carry ids, rule code, band and flag count only, never the inputs or a subject reference. */
public interface OperationsPackEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String eventType, String payloadJson);
}
