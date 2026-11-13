package com.opeshealth.orders_medication.application;

import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;

/** Port: the {@code outpatient_clinical.encounter.recorded} events of a tenant, parsed (the adapter reads them through the platform's OutboxReader, never a table). */
public interface DispenseFeed {
    record Item(String medicationId, int quantity) {}

    record DispenseEvent(String eventId, String facilityId, String encounterId, Instant occurredAt, List<Item> items) {}

    List<DispenseEvent> after(TenantContext ctx, Instant afterAt, String afterEventId, int limit);
}
