package com.opeshealth.hospital_operations.infrastructure;

import com.opeshealth.hospital_operations.application.OperationsException;
import com.opeshealth.hospital_operations.application.PharmacyPort;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockService;
import com.opeshealth.platform.domain.TenantContext;

/** Adapter over orders_medication's PUBLIC application API only (StockService.dispense). */
public class StockPharmacyPort implements PharmacyPort {
    private final StockService stock;

    public StockPharmacyPort(StockService stock) { this.stock = stock; }

    @Override
    public Dispensed dispense(TenantContext ctx, String facilityId, String medicationRef, int quantity, String sourceKey) {
        try {
            var d = stock.dispense(ctx, facilityId, medicationRef, quantity, sourceKey);
            return new Dispensed(d.lotId(), d.name(), d.unit(), d.requested(), d.deducted(), d.missing(), d.replay());
        } catch (StockException e) {
            throw new OperationsException(switch (e.kind()) {
                case FORBIDDEN -> OperationsException.Kind.FORBIDDEN;
                case FACILITY_FORBIDDEN -> OperationsException.Kind.FACILITY_FORBIDDEN;
                case NOT_FOUND -> OperationsException.Kind.NOT_FOUND;
                default -> OperationsException.Kind.INVALID;
            }, e.getMessage());
        }
    }
}
