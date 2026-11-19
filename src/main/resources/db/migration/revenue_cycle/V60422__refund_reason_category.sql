-- Refund reason CATEGORY (minimum necessary for finance-only readers): an enumerated category sits next to the free-text reason. The accountant-only reader sees the category; the
-- free text (which may name the patient or describe care) is shown only to admin and cashier. Existing refunds are backfilled 'other'.
ALTER TABLE revenue_cycle.refund ADD COLUMN reason_category varchar(30) NOT NULL DEFAULT 'other';
ALTER TABLE revenue_cycle.refund ADD CONSTRAINT refund_reason_category_check CHECK (reason_category IN
    ('overpayment', 'duplicate_payment', 'service_not_rendered', 'billing_error', 'insurance_adjustment', 'patient_request', 'other'));
UPDATE revenue_cycle.refund SET reason_category = 'other' WHERE reason_category IS NULL;
