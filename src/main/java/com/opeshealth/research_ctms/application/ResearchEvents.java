package com.opeshealth.research_ctms.application;

import com.opeshealth.platform.domain.TenantContext;

public interface ResearchEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson);
}
