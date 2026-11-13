package com.opeshealth.inpatient_acute.application;

import com.opeshealth.platform.domain.TenantContext;

public interface InpatientEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson);
}
