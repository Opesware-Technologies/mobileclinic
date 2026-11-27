package com.opeshealth.revenue_cycle.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Invoices and payments (BR-010/015/016 as present in the TypeScript engine: createInvoice, recordPayment). Amounts are whole XAF.
 * Differences from TypeScript are listed in D37 (server-computed totals, no overpayment, only open invoices accept payments).
 */
public final class Billing {
    private Billing() {}

    public static class BillingValidationException extends RuntimeException {
        public BillingValidationException(String m) { super(m); }
    }

    public enum Category { CONSULTATION, LAB, PHARMACY, WARD, BED, PROCEDURE;
        public String db() { return name().toLowerCase(); }
        public static Category fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Method { CASH, MOBILE_MONEY, INSURANCE, BANK_TRANSFER;
        public String db() { return name().toLowerCase(); }
        public static Method fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Status { DRAFT, UNPAID, PARTIAL, PAID, VOID;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    /**
     * An invoice line. {@code unpriced} marks an automatic charge for which the clinic configured no tariff: its unit price is 0 and the cashier must price it (never a guessed price).
     * {@code tariffCode} and {@code sourceKey} are set on automatic charge lines only (the tariff that priced it; the business event that produced it).
     */
    public record Line(String description, int quantity, long unitPrice, Category category, boolean unpriced, String tariffCode, String sourceKey) {
        public Line(String description, int quantity, long unitPrice, Category category) { this(description, quantity, unitPrice, category, false, null, null); }

        public Line {
            if (description == null || description.isBlank()) throw new BillingValidationException("line description is required");
            if (quantity <= 0) throw new BillingValidationException("line quantity must be positive");
            if (unitPrice < 0) throw new BillingValidationException("line unit price cannot be negative");
            if (category == null) throw new BillingValidationException("line category is required");
            if (unpriced && unitPrice != 0) throw new BillingValidationException("an unpriced line has unit price 0");
        }

        public long total() { return Math.multiplyExact((long) quantity, unitPrice); }
    }

    /** Pharmacy audit (walk-in counter sale): the patient id of an invoice billed to a walk-in customer starts with this prefix (+ the invoice id); it never names a patient record. */
    public static final String WALK_IN_PREFIX = "walk-in:";

    public record Invoice(String id, String facilityId, String invoiceNumber, String patientId, String patientName, Instant issuedAt, LocalDate dueDate, Status status, List<Line> lines, long subtotal,
                          long tax, long discount, long totalAmount, long balanceDue, String insurancePolicyId, String createdByActor, long version) {
        public Invoice {
            lines = lines == null ? List.of() : List.copyOf(lines);
        }

        /** True when the invoice is billed to a walk-in customer (no patient record). */
        public boolean walkIn() { return patientId != null && patientId.startsWith(WALK_IN_PREFIX); }

        /**
         * Builds an invoice from lines: subtotal = sum of line totals and total = subtotal + tax - discount are computed here (TypeScript trusted client-supplied figures).
         * Tax and discount are amounts supplied by the caller; no rate is invented. A new invoice owes its whole total.
         */
        public static Invoice create(String id, String facilityId, String number, String patientId, String patientName, Instant issuedAt, LocalDate dueDate, Status initial, List<Line> lines,
                                     long tax, long discount, String policyId, String actor) {
            if (lines == null || lines.isEmpty()) throw new BillingValidationException("an invoice needs at least one line");
            if (initial != Status.DRAFT && initial != Status.UNPAID) throw new BillingValidationException("a new invoice is draft or unpaid");
            if (tax < 0 || discount < 0) throw new BillingValidationException("tax and discount cannot be negative");
            if (dueDate == null) throw new BillingValidationException("due date is required");
            long sub;
            try {
                sub = lines.stream().mapToLong(Line::total).reduce(0, Math::addExact);
            } catch (ArithmeticException e) {
                throw new BillingValidationException("amount too large");
            }
            long total = sub + tax - discount;
            if (total < 0) throw new BillingValidationException("discount exceeds subtotal plus tax");
            return new Invoice(id, facilityId, number, patientId, patientName, issuedAt, dueDate, initial, lines, sub, tax, discount, total, total, policyId, actor, 1);
        }

        /**
         * Adds one charge line to an invoice that can still change (draft, unpaid or partial): subtotal, total and balance grow by the line total, status is unchanged.
         * A paid or void invoice is never reopened; the caller opens a new invoice instead.
         */
        public Invoice withLine(Line line) {
            if (status != Status.DRAFT && status != Status.UNPAID && status != Status.PARTIAL) throw new BillingValidationException("the invoice is " + status.db() + " and cannot take new lines");
            long add = line.total();
            java.util.List<Line> next = new java.util.ArrayList<>(lines);
            next.add(line);
            try {
                return new Invoice(id, facilityId, invoiceNumber, patientId, patientName, issuedAt, dueDate, status, next, Math.addExact(subtotal, add), tax, discount, Math.addExact(totalAmount, add),
                        Math.addExact(balanceDue, add), insurancePolicyId, createdByActor, version);
            } catch (ArithmeticException e) {
                throw new BillingValidationException("amount too large");
            }
        }

        /**
         * Prices ONE unpriced charge line (D764): the line gets the supplied unit price (never a computed or guessed one), and subtotal, total and balance grow by quantity x price (whole XAF).
         * Only an invoice that can still change (draft, unpaid, partial) accepts it; a paid or void invoice is never changed. Pricing a line that is already priced is refused here (the service
         * answers an identical repeat as a replay before calling this).
         */
        public Invoice withLinePriced(int position, long unitPrice) {
            if (status != Status.DRAFT && status != Status.UNPAID && status != Status.PARTIAL) throw new BillingValidationException("the invoice is " + status.db() + " and its lines cannot be priced");
            if (position < 0 || position >= lines.size()) throw new BillingValidationException("line not found");
            Line old = lines.get(position);
            if (!old.unpriced()) throw new BillingValidationException("the line is already priced");
            if (unitPrice <= 0) throw new BillingValidationException("the unit price must be a positive whole number of XAF");
            java.util.List<Line> next = new java.util.ArrayList<>(lines);
            try {
                Line priced = new Line(old.description(), old.quantity(), unitPrice, old.category(), false, old.tariffCode(), old.sourceKey());
                long add = priced.total();
                next.set(position, priced);
                return new Invoice(id, facilityId, invoiceNumber, patientId, patientName, issuedAt, dueDate, status, next, Math.addExact(subtotal, add), tax, discount, Math.addExact(totalAmount, add),
                        Math.addExact(balanceDue, add), insurancePolicyId, createdByActor, version);
            } catch (ArithmeticException e) {
                throw new BillingValidationException("amount too large");
            }
        }

        /**
         * Applies a payment: the balance falls by the amount; zero balance => paid, otherwise partial (as TypeScript). Unlike TypeScript the invoice must be
         * unpaid or partial and the amount cannot exceed the balance (TypeScript silently clamped an overpayment to zero and lost the difference).
         */
        public Invoice withPayment(long amount) {
            if (status != Status.UNPAID && status != Status.PARTIAL) throw new BillingValidationException("the invoice is " + status.db() + " and cannot take payments");
            if (amount <= 0) throw new BillingValidationException("payment amount must be positive");
            if (amount > balanceDue) throw new BillingValidationException("payment exceeds the balance due");
            long left = balanceDue - amount;
            return new Invoice(id, facilityId, invoiceNumber, patientId, patientName, issuedAt, dueDate, left == 0 ? Status.PAID : Status.PARTIAL, lines, subtotal, tax, discount, totalAmount, left,
                    insurancePolicyId, createdByActor, version);
        }

        /**
         * Applies an APPROVED refund (W4): the balance grows by the refunded amount, never beyond the total; a refunded invoice is unpaid when nothing is left paid, otherwise partial.
         * A draft or void invoice has nothing to refund.
         */
        public Invoice withRefund(long amount) {
            if (status != Status.PAID && status != Status.PARTIAL) throw new BillingValidationException("the invoice is " + status.db() + " and has no payment to refund");
            if (amount <= 0) throw new BillingValidationException("refund amount must be positive");
            long paid = totalAmount - balanceDue;
            if (amount > paid) throw new BillingValidationException("refund exceeds the amount paid on the invoice");
            long left = balanceDue + amount;
            return new Invoice(id, facilityId, invoiceNumber, patientId, patientName, issuedAt, dueDate, left == totalAmount ? Status.UNPAID : Status.PARTIAL, lines, subtotal, tax, discount, totalAmount, left,
                    insurancePolicyId, createdByActor, version);
        }
    }

    public record Payment(String id, String facilityId, String paymentNumber, String invoiceId, long amount, Method method, String provider, String reference, Instant paidAt, String recordedByActor, String shiftId) {
        public Payment {
            if (amount <= 0) throw new BillingValidationException("payment amount must be positive");
            if (method == null) throw new BillingValidationException("payment method is required");
            if (reference == null) reference = "";
            if (method != Method.CASH && reference.isBlank()) throw new BillingValidationException("a reference is required for non-cash payments");
        }
    }
}
