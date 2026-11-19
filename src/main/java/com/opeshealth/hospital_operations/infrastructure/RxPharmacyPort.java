package com.opeshealth.hospital_operations.infrastructure;

import com.opeshealth.hospital_operations.application.OperationsException;
import com.opeshealth.hospital_operations.application.PharmacyPort;
import com.opeshealth.orders_medication.application.RxService;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.platform.domain.TenantContext;

/** Adapter over orders_medication's PUBLIC application API only (RxService): a worklist dispense runs through the pharmacist-verified prescription order of the consultation. */
public class RxPharmacyPort implements PharmacyPort {
    private final RxService rx;

    public RxPharmacyPort(RxService rx) { this.rx = rx; }

    @Override
    public Dispensed dispenseVerified(TenantContext ctx, String facilityId, String encounterId, String medicationRef, int quantity, String sourceKey, String billingRef) {
        try {
            var d = rx.dispenseForConsultation(ctx, facilityId, encounterId, medicationRef, quantity, sourceKey, billingRef);
            return new Dispensed(d.lotId(), d.name(), d.unit(), d.requested(), d.deducted(), d.missing(), d.replay());
        } catch (StockException e) {
            throw new OperationsException(switch (e.kind()) {
                case FORBIDDEN -> OperationsException.Kind.FORBIDDEN;
                case FACILITY_FORBIDDEN -> OperationsException.Kind.FACILITY_FORBIDDEN;
                case NOT_FOUND -> OperationsException.Kind.NOT_FOUND;
                case VERSION_CONFLICT, PRECONDITION_FAILED -> OperationsException.Kind.VERSION_CONFLICT;
                default -> OperationsException.Kind.INVALID;
            }, e.getMessage());
        }
    }

    @Override
    public Integer remaining(TenantContext ctx, String encounterId, String medicationRef) {
        if (encounterId == null || medicationRef == null) return null;
        try {
            return rx.remainingForConsultation(ctx, encounterId, medicationRef).orElse(null);
        } catch (StockException e) {
            throw new OperationsException(e.kind() == StockException.Kind.FACILITY_FORBIDDEN ? OperationsException.Kind.FACILITY_FORBIDDEN : OperationsException.Kind.FORBIDDEN, e.getMessage());
        }
    }
}
