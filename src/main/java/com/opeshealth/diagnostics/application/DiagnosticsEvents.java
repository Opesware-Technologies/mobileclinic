package com.opeshealth.diagnostics.application;

import com.opeshealth.platform.domain.TenantContext;

public interface DiagnosticsEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson);
}
