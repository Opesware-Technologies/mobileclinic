package com.opeshealth.governance.application;

import com.opeshealth.platform.domain.TenantContext;

public interface GovernanceEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson);
}
