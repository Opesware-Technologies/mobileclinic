package com.opeshealth.home_health_palliative.infrastructure;

import com.opeshealth.home_health_palliative.application.HomeHealthPalliativeEvents;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class OutboxHomeHealthPalliativeEvents implements HomeHealthPalliativeEvents {
    private final JdbcTemplate jdbc;

    public OutboxHomeHealthPalliativeEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateId, String eventType, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, "home_health_palliative_assessment", aggregateId, eventType, payloadJson);
    }
}
