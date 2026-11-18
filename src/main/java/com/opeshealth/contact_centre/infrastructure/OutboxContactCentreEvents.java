package com.opeshealth.contact_centre.infrastructure;

import com.opeshealth.contact_centre.application.ContactCentreEvents;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class OutboxContactCentreEvents implements ContactCentreEvents {
    private final JdbcTemplate jdbc;

    public OutboxContactCentreEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateId, String eventType, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, "contact_centre_assessment", aggregateId, eventType, payloadJson);
    }
}
