package com.opeshealth.hospital_operations.application;

import com.opeshealth.platform.domain.TenantContext;

public interface OperationsEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson);
}
