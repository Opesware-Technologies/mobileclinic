package com.opeshealth.workforce.application;

import com.opeshealth.platform.domain.TenantContext;

public interface WorkforceEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson);
}
