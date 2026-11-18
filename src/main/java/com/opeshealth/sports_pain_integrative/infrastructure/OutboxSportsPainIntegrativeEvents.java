package com.opeshealth.sports_pain_integrative.infrastructure;

import com.opeshealth.sports_pain_integrative.application.SportsPainIntegrativeEvents;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class OutboxSportsPainIntegrativeEvents implements SportsPainIntegrativeEvents {
    private final JdbcTemplate jdbc;

    public OutboxSportsPainIntegrativeEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateId, String eventType, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, "sports_pain_integrative_assessment", aggregateId, eventType, payloadJson);
    }
}
