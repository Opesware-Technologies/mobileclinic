package com.opeshealth.forensic_medico_legal.application;

import com.opeshealth.platform.domain.TenantContext;

/** Outbox port: events carry ids, instrument code, band and flag count only, never the inputs or a patient name. */
public interface ForensicMedicoLegalEvents {
    void publish(TenantContext ctx, String facilityId, String aggregateId, String eventType, String payloadJson);
}
