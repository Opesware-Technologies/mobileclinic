package com.opeshealth.patient_engagement.application;

import com.opeshealth.platform.domain.TenantContext;

public interface EngagementEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson);
}
