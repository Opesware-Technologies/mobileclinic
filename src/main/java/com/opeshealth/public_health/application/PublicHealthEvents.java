package com.opeshealth.public_health.application;

import com.opeshealth.platform.domain.TenantContext;

public interface PublicHealthEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson);
}
