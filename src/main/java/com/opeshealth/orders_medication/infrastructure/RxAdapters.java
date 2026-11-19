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

    /** C-14: billing quote and reversal through revenue_cycle's ChargeAdjustmentService (public API). */
    public static class RevenueBillingWithAdjustments extends RevenueBilling {
        private final com.opeshealth.revenue_cycle.application.ChargeAdjustmentService adjustments;

        public RevenueBillingWithAdjustments(ChargePostingService charges, com.opeshealth.revenue_cycle.application.ChargeAdjustmentService adjustments) { super(charges); this.adjustments = adjustments; }

        @Override
        public Optional<Long> unitPrice(TenantContext ctx, List<String> refs) {
            try { return adjustments.quoteMedication(ctx, refs); } catch (RevenueException e) { return Optional.empty(); }
        }

        @Override
        public Reversed reverse(TenantContext ctx, String sourceKey, String reversalKey, String reason) {
            try {
                var r = adjustments.reverse(ctx, sourceKey, reversalKey, reason);
                return new Reversed(r.invoiceId(), r.amount(), r.replay());
            } catch (RevenueException e) {
                throw new StockException(switch (e.kind()) {
                    case FORBIDDEN -> StockException.Kind.FORBIDDEN;
                    case FACILITY_FORBIDDEN -> StockException.Kind.FACILITY_FORBIDDEN;
                    case NOT_FOUND -> StockException.Kind.NOT_FOUND;
                    case VERSION_CONFLICT, IDEMPOTENCY_CONFLICT -> StockException.Kind.CONFLICT;
                    default -> StockException.Kind.INVALID;
                }, e.getMessage());
            }
        }
    }

    /** C-14: the patient banner, read through patient_access's PatientBannerService (facility access is enforced there). Weight is not on the platform patient record: null, never estimated. */
    public static class BannerPatients implements RxPorts.Patients {
        private final com.opeshealth.patient_access.application.mobile.PatientBannerService banners;

        public BannerPatients(com.opeshealth.patient_access.application.mobile.PatientBannerService banners) { this.banners = banners; }

        @Override
        public Optional<PatientBanner> find(TenantContext ctx, String patientId) {
            try {
                var b = banners.banner(ctx, patientId);
                return Optional.of(new PatientBanner(b.patientId(), b.fullName(), b.ageYears(), b.sex(), b.mrn(), b.allergies(), b.allergiesRecorded(), null));
            } catch (com.opeshealth.platform.application.forms.FormRegister.Failure f) {
                if (f.kind() == com.opeshealth.platform.application.forms.FormRegister.Failure.Kind.NOT_FOUND) return Optional.empty();
                if (f.kind() == com.opeshealth.platform.application.forms.FormRegister.Failure.Kind.FACILITY_FORBIDDEN) throw new StockException(StockException.Kind.FACILITY_FORBIDDEN, f.getMessage());
                throw new StockException(StockException.Kind.FORBIDDEN, f.getMessage());
            }
        }
    }
}
