package com.opeshealth.dermatology_wound_care.infrastructure;

import com.opeshealth.dermatology_wound_care.application.DermatologyWoundCareEvents;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class OutboxDermatologyWoundCareEvents implements DermatologyWoundCareEvents {
    private final JdbcTemplate jdbc;

    public OutboxDermatologyWoundCareEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateId, String eventType, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, "dermatology_wound_care_assessment", aggregateId, eventType, payloadJson);
    }
}
