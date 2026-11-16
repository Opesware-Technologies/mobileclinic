package com.opeshealth.home_health_palliative.application;

import com.opeshealth.platform.domain.TenantContext;

/** Outbox port: events carry ids, instrument code, band and flag count only, never the inputs or a patient name. */
public interface HomeHealthPalliativeEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String eventType, String payloadJson);
}
