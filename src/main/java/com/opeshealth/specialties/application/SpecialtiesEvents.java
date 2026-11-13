package com.opeshealth.specialties.application;

import com.opeshealth.platform.domain.TenantContext;

public interface SpecialtiesEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson);
}
