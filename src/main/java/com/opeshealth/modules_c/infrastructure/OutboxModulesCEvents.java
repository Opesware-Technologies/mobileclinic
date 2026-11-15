package com.opeshealth.modules_c.infrastructure;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.modules_c.application.ModulesCEvents;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class OutboxModulesCEvents implements ModulesCEvents {
    private final JdbcTemplate jdbc;

    public OutboxModulesCEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, aggregateType, aggregateId, eventType, payloadJson);
    }
}
