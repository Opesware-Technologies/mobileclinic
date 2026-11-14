package com.opeshealth.orders_medication.infrastructure.sync;

import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockService;
import com.opeshealth.orders_medication.domain.StockLot;
import com.opeshealth.platform.application.EntitySyncHandler;
import com.opeshealth.platform.application.SyncModuleGate;
import com.opeshealth.platform.application.SyncPayloads;
import com.opeshealth.platform.application.SyncRejectedException;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.time.LocalDate;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/**
 * Offline-sync handler for stock receipts (D126). The only offline stock event is a goods receipt: dispensing deducts stock through the encounter outbox
 * (DispenseConsumer) and adjustments/write-offs are not offline operations. CREATE-ONLY (recordId = idempotency key), DELETE refused (the stock ledger is
 * append-only), on the review list (a version mismatch is queued for a human). The lot's facility is the change's facility (already ABAC-checked by the
 * sync service); a payload naming a different facility is rejected. On-hand quantities, lot id, movement rows, actor and timestamps are server-owned.
 * Gated by {@code api.orders_medication}. The service MUST be built with {@code CallerTransaction}.
 */
public final class StockSyncHandlers {
    private StockSyncHandlers() {}

    public static final String FLAG = "api.orders_medication";

    public record ReceiptSync(String facilityId, String name, String genericName, String category, String form, String unit, Integer quantity, Integer minThreshold,
                              String batchNumber, String expiryDate) {}

    public static List<EntitySyncHandler> of(StockService service, JsonMapper mapper, TenantFeatureFlags flags) { return List.of(new ReceiptHandler(service, mapper, flags)); }

    static final class ReceiptHandler implements EntitySyncHandler {
        private final StockService service;
        private final JsonMapper mapper;
        private final TenantFeatureFlags flags;

        ReceiptHandler(StockService service, JsonMapper mapper, TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "stock_receipt"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            SyncModuleGate.require(flags, ctx, FLAG);
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("stock ledger entries cannot be deleted");
            ReceiptSync in = SyncPayloads.parse(mapper, c.payloadJson(), ReceiptSync.class);
            if (in.facilityId() != null && !in.facilityId().equals(c.facilityId())) throw new SyncRejectedException("payload facility differs from the change facility");
            if (in.quantity() == null || in.minThreshold() == null || in.expiryDate() == null) throw new SyncRejectedException("quantity, minThreshold and expiryDate are required");
            LocalDate expiry;
            try {
                expiry = LocalDate.parse(in.expiryDate());
            } catch (RuntimeException e) {
                throw new SyncRejectedException("invalid expiryDate");
            }
            StockLot.Category category = SyncPayloads.vocab(in.category(), StockLot.Category::fromDb, "category");
            StockLot.Form form = SyncPayloads.vocab(in.form(), StockLot.Form::fromDb, "form");
            if (category == null || form == null) throw new SyncRejectedException("category and form are required");
            SyncPayloads.run(() -> service.receive(ctx, new StockService.ReceiveInput(c.facilityId(), in.name(), in.genericName(), category, form, in.unit(), in.quantity(), in.minThreshold(),
                    in.batchNumber(), expiry), "sync:stock_receipt:" + c.recordId()), StockException.class);
        }
    }
}
