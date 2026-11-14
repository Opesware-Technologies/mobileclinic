package com.opeshealth.hospital_operations.infrastructure;

import com.opeshealth.hospital_operations.application.OperationsEvents;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class OutboxOperationsEvents implements OperationsEvents {
    private final JdbcTemplate jdbc;

    public OutboxOperationsEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, aggregateType, aggregateId, eventType, payloadJson);
    }
}
