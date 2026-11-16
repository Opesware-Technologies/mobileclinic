package com.opeshealth.specialty_pack.infrastructure;

import com.opeshealth.specialty_pack.application.SpecialtyPackEvents;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class OutboxSpecialtyPackEvents implements SpecialtyPackEvents {
    private final JdbcTemplate jdbc;

    public OutboxSpecialtyPackEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateId, String eventType, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, "specialty_pack_assessment", aggregateId, eventType, payloadJson);
    }
}
