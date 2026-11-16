package com.opeshealth.behavioural_health.application;

import com.opeshealth.platform.domain.TenantContext;

/** Outbox port: events carry ids, instrument code, band and flag count only, never the inputs or a patient name. */
public interface BehaviouralHealthEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String eventType, String payloadJson);
}
