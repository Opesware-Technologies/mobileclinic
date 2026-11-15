package com.opeshealth.modules_c.application;

import com.opeshealth.platform.domain.TenantContext;

public interface ModulesCEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson);
}
