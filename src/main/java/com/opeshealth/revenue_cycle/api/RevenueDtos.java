package com.opeshealth.revenue_cycle.api;

import com.opeshealth.revenue_cycle.domain.Billing.*;
import java.util.List;

/** Wire format of the revenue_cycle API (OpenAPI schemas in openapi/opes-v1.json). Amounts are whole XAF integers; enumerations are lower-case strings as in the TypeScript app. */
public final class RevenueDtos {
    private RevenueDtos() {}

    public record LineDto(String description, int quantity, long unitPrice, String category) {}
    public record LineView(String description, int quantity, long unitPrice, long total, String category) {}

    public record InvoiceRequest(String patientId, String dueDate, String status, List<LineDto> lines, Long tax, Long discount, String insurancePolicyId) {}

    public record InvoiceView(String id, String facilityId, String invoiceNumber, String patientId, String patientName, String issuedAt, String dueDate, String status, List<LineView> lines, long subtotal,
                              long tax, long discount, long totalAmount, long balanceDue, String insurancePolicyId, long version) {}

    public record InvoicePage(List<InvoiceView> items, String nextCursor) {}

    public record PaymentRequest(long amount, String method, String provider, String reference) {}

    public record PaymentView(String id, String facilityId, String paymentNumber, String invoiceId, long amount, String method, String provider, String reference, String paidAt) {}

    public record PaymentPage(List<PaymentView> items, String nextCursor) {}

    public static InvoiceView view(Invoice i) {
        return new InvoiceView(i.id(), i.facilityId(), i.invoiceNumber(), i.patientId(), i.patientName(), i.issuedAt().toString(), i.dueDate().toString(), i.status().db(),
                i.lines().stream().map(l -> new LineView(l.description(), l.quantity(), l.unitPrice(), l.total(), l.category().db())).toList(), i.subtotal(), i.tax(), i.discount(), i.totalAmount(), i.balanceDue(),
                i.insurancePolicyId(), i.version());
    }

    public static PaymentView view(Payment p) {
        return new PaymentView(p.id(), p.facilityId(), p.paymentNumber(), p.invoiceId(), p.amount(), p.method().db(), p.provider(), p.reference(), p.paidAt().toString());
    }
}
