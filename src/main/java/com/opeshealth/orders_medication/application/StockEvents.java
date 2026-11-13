package com.opeshealth.orders_medication.application;

import com.opeshealth.platform.domain.TenantContext;

/** Domain events through the platform transactional outbox (in the caller's transaction). */
public interface StockEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson);
}
