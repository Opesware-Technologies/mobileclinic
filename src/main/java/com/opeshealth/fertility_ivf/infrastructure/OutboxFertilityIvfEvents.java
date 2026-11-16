package com.opeshealth.fertility_ivf.infrastructure;

import com.opeshealth.fertility_ivf.application.FertilityIvfEvents;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class OutboxFertilityIvfEvents implements FertilityIvfEvents {
    private final JdbcTemplate jdbc;

    public OutboxFertilityIvfEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateId, String eventType, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, "fertility_ivf_assessment", aggregateId, eventType, payloadJson);
    }
}
