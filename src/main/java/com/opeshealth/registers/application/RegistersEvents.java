package com.opeshealth.registers.application;

import com.opeshealth.platform.domain.TenantContext;

public interface RegistersEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson);
}
