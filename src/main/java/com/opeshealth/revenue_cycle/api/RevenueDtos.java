package com.opeshealth.revenue_cycle.api;

import com.opeshealth.revenue_cycle.domain.Billing.*;
import java.util.List;

/** Wire format of the revenue_cycle API (OpenAPI schemas in openapi/opes-v1.json). Amounts are whole XAF integers; enumerations are lower-case strings as in the TypeScript app. */
public final class RevenueDtos {
    private RevenueDtos() {}

    public record LineDto(String description, int quantity, long unitPrice, String category) {}
    public record LineView(String description, int quantity, long unitPrice, long total, String category, boolean unpriced, String tariffCode) {}

    public record InvoiceRequest(String patientId, String dueDate, String status, List<LineDto> lines, Long tax, Long discount, String insurancePolicyId) {}

    public record InvoiceView(String id, String facilityId, String invoiceNumber, String patientId, String patientName, String issuedAt, String dueDate, String status, List<LineView> lines, long subtotal,
                              long tax, long discount, long totalAmount, long balanceDue, String insurancePolicyId, long version) {}

    /** Price an unpriced charge line (D764): the unit price is supplied by the caller, whole XAF; the server never guesses one. */
    public record PriceLineRequest(tools.jackson.databind.JsonNode unitPrice) {}   // a JsonNode so that 12.5 or "12" is refused instead of silently truncated
    public record PricedLineView(InvoiceView invoice, int position, boolean replay) {}
    public record InvoicePage(List<InvoiceView> items, String nextCursor) {}

    public record PaymentRequest(long amount, String method, String provider, String reference) {}

    public record PaymentView(String id, String facilityId, String paymentNumber, String invoiceId, long amount, String method, String provider, String reference, String paidAt, String shiftId) {}

    public record ReconcileRequest(String status, String statementReference, String note) {}

    public record ReconciliationView(String paymentId, String status, String statementReference, String note, String reconciledAt, String reconciledBy) {}

    public record PaymentPage(List<PaymentView> items, String nextCursor) {}

    public static InvoiceView view(Invoice i) {
        return new InvoiceView(i.id(), i.facilityId(), i.invoiceNumber(), i.patientId(), i.patientName(), i.issuedAt().toString(), i.dueDate().toString(), i.status().db(),
                i.lines().stream().map(l -> new LineView(l.description(), l.quantity(), l.unitPrice(), l.total(), l.category().db(), l.unpriced(), l.tariffCode())).toList(), i.subtotal(), i.tax(), i.discount(), i.totalAmount(), i.balanceDue(),
                i.insurancePolicyId(), i.version());
    }

    public static ReconciliationView view(com.opeshealth.revenue_cycle.application.RevenueRepository.Reconciliation r) {
        return new ReconciliationView(r.paymentId(), r.status(), r.statementReference(), r.note(), r.reconciledAt() == null ? null : r.reconciledAt().toString(), r.reconciledBy());
    }

    public static PaymentView view(Payment p) {
        return new PaymentView(p.id(), p.facilityId(), p.paymentNumber(), p.invoiceId(), p.amount(), p.method().db(), p.provider(), p.reference(), p.paidAt().toString(), p.shiftId());
    }

    // ---- conventions, letters of guarantee, cashier shifts (D40)
    public record ConventionRequest(String payerName, String payerType, int negotiatedDiscountPct, int defaultCoPayPct, long annualCeilingPerBeneficiaryXaf, String claimSubmissionChannel, int paymentTermsDays,
                                    String validFrom, String validUntil, String status, String contactPerson, String contactPhone) {}
    public record ConventionView(String id, String conventionCode, String payerName, String payerType, int negotiatedDiscountPct, int defaultCoPayPct, long annualCeilingPerBeneficiaryXaf, String claimSubmissionChannel,
                                 int paymentTermsDays, String validFrom, String validUntil, String status, String contactPerson, String contactPhone, long version) {}
    public record ConventionPage(List<ConventionView> items, String nextCursor) {}

    public record LetterRequest(String patientId, String conventionId, int coveragePct, long ceilingAmountXaf, List<String> coveredServices, String issuedAt, String expiresAt, String diagnosisCode, String notes) {}
    public record ConsumeRequest(long amountXaf, String reference) {}
    public record LetterView(String id, String facilityId, String pecNumber, String patientId, String patientName, String conventionId, String payerName, int coveragePct, long ceilingAmountXaf, long consumedAmountXaf,
                             long remainingAmountXaf, List<String> coveredServices, String issuedAt, String expiresAt, String diagnosisCode, String status, String notes, long version) {}
    public record LetterPage(List<LetterView> items, String nextCursor) {}

    public record ShiftRequest(String facilityId, String cashierName, String deskName, long openingFloatXaf, String notes) {}
    public record CloseShiftRequest(long countedPhysicalCashXaf, String supervisorSignOff, String notes) {}
    public record ShiftView(String id, String facilityId, String shiftCode, String cashierName, String deskName, String openedAt, String closedAt, String status, long openingFloatXaf, long cashCollectedXaf,
                            long mtnMomoCollectedXaf, long orangeMoneyCollectedXaf, long insurancePecVouchersXaf, long refundsDisbursedXaf, long expectedClosingCashXaf, Long countedPhysicalCashXaf, Long varianceXaf,
                            String supervisorSignOff, String notes, long version) {}
    public record ShiftPage(List<ShiftView> items, String nextCursor) {}

    public static ConventionView view(com.opeshealth.revenue_cycle.domain.Cash.Convention c) {
        return new ConventionView(c.id(), c.code(), c.payerName(), c.payerType().db(), c.negotiatedDiscountPct(), c.defaultCoPayPct(), c.annualCeilingPerBeneficiaryXaf(), c.channel().db(), c.paymentTermsDays(),
                c.validFrom().toString(), c.validUntil().toString(), c.status().db(), c.contactPerson(), c.contactPhone(), c.version());
    }

    public static LetterView view(com.opeshealth.revenue_cycle.domain.Cash.Letter l) {
        return new LetterView(l.id(), l.facilityId(), l.pecNumber(), l.patientId(), l.patientName(), l.conventionId(), l.payerName(), l.coveragePct(), l.ceilingAmountXaf(), l.consumedAmountXaf(), l.remainingXaf(),
                l.coveredServices().stream().map(com.opeshealth.revenue_cycle.domain.Cash.Service::db).toList(), l.issuedAt().toString(), l.expiresAt().toString(), l.diagnosisCode(), l.status().db(), l.notes(), l.version());
    }

    public static ShiftView view(com.opeshealth.revenue_cycle.domain.Cash.Shift s) {
        return new ShiftView(s.id(), s.facilityId(), s.shiftCode(), s.cashierName(), s.deskName(), s.openedAt().toString(), s.closedAt() == null ? null : s.closedAt().toString(), s.status().db(), s.openingFloatXaf(),
                s.cashCollectedXaf(), s.mtnMomoCollectedXaf(), s.orangeMoneyCollectedXaf(), s.insurancePecVouchersXaf(), s.refundsDisbursedXaf(), s.expectedClosingCashXaf(), s.countedPhysicalCashXaf(), s.varianceXaf(),
                s.supervisorSignOff(), s.notes(), s.version());
    }
}
