package com.opeshealth.forensic_medico_legal.infrastructure;

import com.opeshealth.forensic_medico_legal.application.ForensicMedicoLegalEvents;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class OutboxForensicMedicoLegalEvents implements ForensicMedicoLegalEvents {
    private final JdbcTemplate jdbc;

    public OutboxForensicMedicoLegalEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateId, String eventType, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, "forensic_medico_legal_assessment", aggregateId, eventType, payloadJson);
    }
}
