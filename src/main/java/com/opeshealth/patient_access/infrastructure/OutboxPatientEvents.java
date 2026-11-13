package com.opeshealth.patient_access.infrastructure;

import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Writes domain events to the platform transactional outbox in the caller's transaction. */
public class OutboxPatientEvents implements PatientService.Events {
    private final JdbcTemplate jdbc;

    public OutboxPatientEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateId, String type, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) "
                + "values (?, ?, ?, 'patient', ?, ?, ?::jsonb)", UUID.randomUUID(), ctx.tenantId(), facilityId, aggregateId, type, payloadJson);
    }
}
