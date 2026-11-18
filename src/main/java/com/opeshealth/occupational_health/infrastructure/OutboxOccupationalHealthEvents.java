package com.opeshealth.occupational_health.infrastructure;

import com.opeshealth.occupational_health.application.OccupationalHealthEvents;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class OutboxOccupationalHealthEvents implements OccupationalHealthEvents {
    private final JdbcTemplate jdbc;

    public OutboxOccupationalHealthEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateId, String eventType, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, "occupational_health_assessment", aggregateId, eventType, payloadJson);
    }
}
