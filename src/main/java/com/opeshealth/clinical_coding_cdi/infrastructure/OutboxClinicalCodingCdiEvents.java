package com.opeshealth.clinical_coding_cdi.infrastructure;

import com.opeshealth.clinical_coding_cdi.application.ClinicalCodingCdiEvents;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class OutboxClinicalCodingCdiEvents implements ClinicalCodingCdiEvents {
    private final JdbcTemplate jdbc;

    public OutboxClinicalCodingCdiEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateId, String eventType, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, "clinical_coding_cdi_assessment", aggregateId, eventType, payloadJson);
    }
}
