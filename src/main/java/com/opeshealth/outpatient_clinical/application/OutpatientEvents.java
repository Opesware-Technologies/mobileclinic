package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.platform.domain.TenantContext;

/** Domain events through the platform's transactional outbox (written in the caller's transaction). */
public interface OutpatientEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson);
}
