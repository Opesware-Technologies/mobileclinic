package com.opeshealth.outpatient_clinical.infrastructure;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class OutboxOutpatientEvents implements OutpatientEvents {
    private final JdbcTemplate jdbc;

    public OutboxOutpatientEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, aggregateType, aggregateId, eventType, payloadJson);
    }
}
