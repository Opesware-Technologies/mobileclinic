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

    /** Pharmacy audit: supplierName, supplierReference (delivery note), unitCostXaf and sellingPriceXaf are optional (whole XAF, >= 0). */
    public record ReceiveRequest(String facilityId, String name, String genericName, String category, String form, String unit, Integer quantity, Integer minThreshold, String batchNumber, String expiryDate,
                                 String supplierName, String supplierReference, Long unitCostXaf, Long sellingPriceXaf) {}

    public record LotView(String id, String facilityId, String name, String genericName, String category, String form, String unit, Integer minThreshold, String batchNumber, String expiryDate,
                          int stockQuantity, boolean lowStock, boolean expired, long version, String status, boolean usable, String thresholdState,
                          String supplierName, String supplierReference, Long unitCostXaf, Long sellingPriceXaf) {}

    public record LotPage(List<LotView> items, String nextCursor) {}

    public record SummaryView(int lots, long totalUnits, int lowStockLots) {}

    public record MovementView(long id, String lotId, String kind, int quantity, int balanceAfter, String reference, String reason, boolean expiredLot, String actor, String occurredAt, String fefoRecommendedLot, String fefoOverrideReason, String fefoAuthorisedBy) {}

    public record MovementPage(List<MovementView> items, String nextCursor) {}

    public record ShortfallView(String id, String facilityId, String lotId, String medicationRef, String reference, int requested, int deducted, int missing, String reason, String status,
                                String resolution, String resolvedBy, String resolvedAt, String createdAt,
                                String resolutionType, String resolutionRef, Integer resolutionQuantity, String resolutionLotId) {}

    public record ShortfallPage(List<ShortfallView> items, String nextCursor) {}

    public record StatusChangeRequest(String status, String reason, String expiryDate, Long expectedVersion) {}
    public record DispenseRequest(String facilityId, String medicationRef, Integer quantity, String chosenLotId, String overrideReason) {}
    /** {@code unitPriceXaf}: the selling price recorded on the (first) lot deducted, null when none was recorded; {@code totalXaf} = deducted x unitPriceXaf (walk-in counter sale: the client invoices these). */
    public record DispenseView(String lotId, String name, String unit, int requested, int deducted, int missing, boolean replay, Long unitPriceXaf, Long totalXaf) {}
    public record FefoRecommendationView(String lotId, LotView recommended, int usableLots) {}

    public record ResolutionRequest(String type, String reason, String reference, Integer quantity, String lotId, String sourceLotId) {}
    public record ThresholdRequest(String facilityId, String itemName, Integer minThreshold) {}
    public record ThresholdView(String facilityId, String itemName, int minThreshold) {}
    public record CountLineRequest(String itemName, String genericName, String category, String form, String unit, String batchNumber, String expiryDate, String shelf, Integer countedQuantity) {}
    public record CountRequest(String facilityId, String countedOn, List<CountLineRequest> lines) {}
    public record CountSignRequest(String signerRole) {}
    public record CountLineView(int lineNo, String itemName, String genericName, String category, String form, String unit, String batchNumber, String expiryDate, String shelf, int countedQuantity, int expectedQuantity, int variance) {}
    public record CountSignatureView(String signerRole, String signer, String signedAt) {}
    public record CountView(String id, String facilityId, String countedOn, String status, String createdBy, String createdAt, String appliedAt, boolean approved, List<CountLineView> lines, List<CountSignatureView> signatures) {}
    public record CountPage(List<CountView> items, String nextCursor) {}

    public record ResolveRequest(String resolution) {}
    public record DecrementRequest(Integer quantity) {}

    static StockService.ReceiveInput receive(ReceiveRequest r) {
        try {
            if (r.quantity() == null) throw new StockException(Kind.INVALID, "quantity is required");
            if (r.category() == null || r.form() == null) throw new StockException(Kind.INVALID, "category and form are required");
            return new StockService.ReceiveInput(r.facilityId(), r.name(), r.genericName(), StockLot.Category.fromDb(r.category()), StockLot.Form.fromDb(r.form()), r.unit(), r.quantity(), r.minThreshold(),
                    r.batchNumber(), r.expiryDate() == null || r.expiryDate().isBlank() ? null : LocalDate.parse(r.expiryDate()), r.supplierName(), r.supplierReference(), r.unitCostXaf(), r.sellingPriceXaf());
        } catch (IllegalArgumentException | java.time.format.DateTimeParseException e) {
            throw new StockException(Kind.INVALID, "invalid category, form or expiryDate");
        }
    }

    static DispenseView view(StockService.Dispensed d) { return view(d, null); }

    static DispenseView view(StockService.Dispensed d, Long unitPriceXaf) {
        return new DispenseView(d.lotId(), d.name(), d.unit(), d.requested(), d.deducted(), d.missing(), d.replay(), unitPriceXaf, unitPriceXaf == null ? null : unitPriceXaf * d.deducted());
    }

    static FefoRecommendationView view(StockService.FefoRecommendation r) { return new FefoRecommendationView(r.lotId(), r.recommended() == null ? null : view(r.recommended()), r.usableLots()); }

    static ThresholdView view(StockService.Threshold t) { return new ThresholdView(t.facilityId(), t.itemName(), t.minThreshold()); }

    static CountView view(com.opeshealth.orders_medication.domain.StockCount c) {
        return new CountView(c.id(), c.facilityId(), c.countedOn().toString(), c.status().db(), c.createdBy(), c.createdAt().toString(), c.appliedAt() == null ? null : c.appliedAt().toString(), c.approved(),
                c.lines().stream().map(l -> new CountLineView(l.lineNo(), l.itemName(), l.genericName(), l.category().db(), l.form().db(), l.unit(), l.batchNumber(), l.expiryDate() == null ? null : l.expiryDate().toString(), l.shelf(), l.countedQuantity(), l.expectedQuantity(), l.variance())).toList(),
                c.signatures().stream().map(g -> new CountSignatureView(g.role().db(), g.signer(), g.signedAt().toString())).toList());
    }

    static StockService.ResolutionInput resolution(ResolutionRequest r) {
        try {
            return new StockService.ResolutionInput(r.type() == null ? null : Shortfall.ResolutionType.fromDb(r.type()), r.reason(), r.reference(), r.quantity(), r.lotId(), r.sourceLotId());
        } catch (IllegalArgumentException e) {
            throw new StockException(Kind.INVALID, "invalid resolution type");
        }
    }

    static LotView view(StockLot l) {
        return new LotView(l.id(), l.facilityId(), l.name(), l.genericName(), l.category().db(), l.form().db(), l.unit(), l.minThreshold(), l.batchNumber(), l.expiryDate() == null ? null : l.expiryDate().toString(), l.onHand(), l.isLow(),
                l.isExpiredOn(LocalDate.now(java.time.ZoneOffset.UTC)), l.version(), l.effectiveStatus(LocalDate.now(java.time.ZoneOffset.UTC)).db(), l.isUsableOn(LocalDate.now(java.time.ZoneOffset.UTC)), l.thresholdSet() ? "set" : "UNSET",
                l.receipt().supplierName(), l.receipt().supplierReference(), l.receipt().unitCostXaf(), l.receipt().sellingPriceXaf());
    }

    static MovementView view(StockMovement m) {
        return new MovementView(m.id(), m.lotId(), m.kind().db(), m.quantity(), m.balanceAfter(), m.reference(), m.reason(), m.expiredLot(), m.actor(), m.occurredAt().toString(), m.fefoRecommendedLot(), m.fefoOverrideReason(), m.fefoAuthorisedBy());
    }

    static ShortfallView view(Shortfall s) {
        return new ShortfallView(s.id(), s.facilityId(), s.lotId(), s.medicationRef(), s.reference(), s.requested(), s.deducted(), s.missing(), s.reason(), s.status().db(), s.resolution(), s.resolvedBy(),
                s.resolvedAt() == null ? null : s.resolvedAt().toString(), s.createdAt().toString(),
                s.resolutionType() == null ? null : s.resolutionType().db(), s.resolutionRef(), s.resolutionQuantity(), s.resolutionLotId());
    }
}
