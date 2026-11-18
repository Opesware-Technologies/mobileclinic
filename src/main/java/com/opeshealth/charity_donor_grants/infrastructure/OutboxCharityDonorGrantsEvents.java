package com.opeshealth.charity_donor_grants.infrastructure;

import com.opeshealth.charity_donor_grants.application.CharityDonorGrantsEvents;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class OutboxCharityDonorGrantsEvents implements CharityDonorGrantsEvents {
    private final JdbcTemplate jdbc;

    public OutboxCharityDonorGrantsEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateId, String eventType, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, "charity_donor_grants_assessment", aggregateId, eventType, payloadJson);
    }
}
