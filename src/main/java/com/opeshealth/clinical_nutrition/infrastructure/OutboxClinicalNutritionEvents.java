package com.opeshealth.clinical_nutrition.infrastructure;

import com.opeshealth.clinical_nutrition.application.ClinicalNutritionEvents;
import com.opeshealth.platform.domain.TenantContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class OutboxClinicalNutritionEvents implements ClinicalNutritionEvents {
    private final JdbcTemplate jdbc;

    public OutboxClinicalNutritionEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateId, String eventType, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, "clinical_nutrition_assessment", aggregateId, eventType, payloadJson);
    }
}
