package com.opeshealth.chw_mobile.infrastructure;

import com.opeshealth.chw_mobile.application.ChwMobileEvents;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class OutboxChwMobileEvents implements ChwMobileEvents {
    private final JdbcTemplate jdbc;

    public OutboxChwMobileEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateId, String eventType, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, "chw_mobile_assessment", aggregateId, eventType, payloadJson);
    }
}
