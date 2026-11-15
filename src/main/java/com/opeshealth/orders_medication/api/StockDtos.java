package com.opeshealth.orders_medication.api;

import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.application.StockService;
import com.opeshealth.orders_medication.domain.Shortfall;
import com.opeshealth.orders_medication.domain.StockLot;
import com.opeshealth.orders_medication.domain.StockMovement;
import java.time.LocalDate;
import java.util.List;

/** Wire format of the pharmacy stock API (OpenAPI schemas in openapi/opes-v1.json). Enumerations are lower-case strings as in the TypeScript app. */
public final class StockDtos {
    private StockDtos() {}

    public record ReceiveRequest(String facilityId, String name, String genericName, String category, String form, String unit, Integer quantity, Integer minThreshold, String batchNumber, String expiryDate) {}

    public record LotView(String id, String facilityId, String name, String genericName, String category, String form, String unit, int minThreshold, String batchNumber, String expiryDate,
                          int stockQuantity, boolean lowStock, boolean expired, long version) {}

    public record LotPage(List<LotView> items, String nextCursor) {}

    public record SummaryView(int lots, long totalUnits, int lowStockLots) {}

    public record MovementView(long id, String lotId, String kind, int quantity, int balanceAfter, String reference, String reason, boolean expiredLot, String actor, String occurredAt) {}

    public record MovementPage(List<MovementView> items, String nextCursor) {}

    public record ShortfallView(String id, String facilityId, String lotId, String medicationRef, String reference, int requested, int deducted, int missing, String reason, String status,
                                String resolution, String resolvedBy, String resolvedAt, String createdAt) {}

    public record ShortfallPage(List<ShortfallView> items, String nextCursor) {}

    public record ResolveRequest(String resolution) {}
    public record DecrementRequest(Integer quantity) {}

    static StockService.ReceiveInput receive(ReceiveRequest r) {
        try {
            if (r.quantity() == null || r.minThreshold() == null || r.expiryDate() == null) throw new StockException(Kind.INVALID, "quantity, minThreshold and expiryDate are required");
            if (r.category() == null || r.form() == null) throw new StockException(Kind.INVALID, "category and form are required");
            return new StockService.ReceiveInput(r.facilityId(), r.name(), r.genericName(), StockLot.Category.fromDb(r.category()), StockLot.Form.fromDb(r.form()), r.unit(), r.quantity(), r.minThreshold(),
                    r.batchNumber(), LocalDate.parse(r.expiryDate()));
        } catch (IllegalArgumentException | java.time.format.DateTimeParseException e) {
            throw new StockException(Kind.INVALID, "invalid category, form or expiryDate");
        }
    }

    static LotView view(StockLot l) {
        return new LotView(l.id(), l.facilityId(), l.name(), l.genericName(), l.category().db(), l.form().db(), l.unit(), l.minThreshold(), l.batchNumber(), l.expiryDate().toString(), l.onHand(), l.isLow(),
                l.isExpiredOn(LocalDate.now(java.time.ZoneOffset.UTC)), l.version());
    }

    static MovementView view(StockMovement m) {
        return new MovementView(m.id(), m.lotId(), m.kind().db(), m.quantity(), m.balanceAfter(), m.reference(), m.reason(), m.expiredLot(), m.actor(), m.occurredAt().toString());
    }

    static ShortfallView view(Shortfall s) {
        return new ShortfallView(s.id(), s.facilityId(), s.lotId(), s.medicationRef(), s.reference(), s.requested(), s.deducted(), s.missing(), s.reason(), s.status().db(), s.resolution(), s.resolvedBy(),
                s.resolvedAt() == null ? null : s.resolvedAt().toString(), s.createdAt().toString());
    }
}
