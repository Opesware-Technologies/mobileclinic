package com.opeshealth.orders_medication.infrastructure;

import com.opeshealth.orders_medication.application.RxPorts;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.outpatient_clinical.application.EncounterService;
import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.ChargePostingService;
import com.opeshealth.revenue_cycle.application.RevenueException;
import java.util.List;
import java.util.Optional;

/** Adapters of the prescription lifecycle over other modules' PUBLIC application APIs only. */
public final class RxAdapters {
    private RxAdapters() {}

    /** The consultation, read through outpatient_clinical's EncounterService (facility access is enforced there). */
    public static class EncounterConsultations implements RxPorts.Consultations {
        private final EncounterService encounters;

        public EncounterConsultations(EncounterService encounters) { this.encounters = encounters; }

        @Override
        public Optional<Consultation> find(TenantContext ctx, String encounterId) {
            try {
                var e = encounters.consultationRef(ctx, encounterId);
                return Optional.of(new Consultation(e.id(), e.facilityId(), e.patientId()));
            } catch (OutpatientException ex) {
                if (ex.kind() == OutpatientException.Kind.NOT_FOUND) return Optional.empty();
                throw new StockException(ex.kind() == OutpatientException.Kind.FACILITY_FORBIDDEN ? StockException.Kind.FACILITY_FORBIDDEN : StockException.Kind.FORBIDDEN, ex.getMessage());
            }
        }
    }

    /** The invoice line, posted through revenue_cycle's ChargePostingService (priced from the clinic tariff, never guessed; idempotent on the source key). */
    public static class RevenueBilling implements RxPorts.Billing {
        private final ChargePostingService charges;

        public RevenueBilling(ChargePostingService charges) { this.charges = charges; }

        @Override
        public Posted post(TenantContext ctx, String patientId, List<String> refs, String description, int quantity, String sourceKey) {
            try {
                var p = charges.post(ctx, new ChargePostingService.ChargeRequest(patientId, ChargePostingService.ChargeKind.MEDICATION, refs, description, quantity, sourceKey));
                return new Posted(p.invoiceId(), p.unpriced(), p.duplicate());
            } catch (RevenueException e) {
                throw new StockException(switch (e.kind()) {
                    case FORBIDDEN -> StockException.Kind.FORBIDDEN;
                    case FACILITY_FORBIDDEN -> StockException.Kind.FACILITY_FORBIDDEN;
                    case NOT_FOUND -> StockException.Kind.NOT_FOUND;
                    default -> StockException.Kind.INVALID;
                }, e.getMessage());
            }
        }
    }
}
