package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.domain.TenantContext;

public interface RevenueEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson);
}
