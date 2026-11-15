-- Payment reconciliation: the clinic records the merchant-statement reference it matched (or could not match) against a payment. No provider calls; clinic-entered only.
ALTER TABLE revenue_cycle.payment
    ADD COLUMN reconciliation_status varchar(15) CHECK (reconciliation_status IN ('matched', 'mismatch')),
    ADD COLUMN statement_reference   varchar(120),
    ADD COLUMN reconciliation_note   varchar(500),
    ADD COLUMN reconciled_at         timestamptz,
    ADD COLUMN reconciled_by         varchar(120);
GRANT SELECT, INSERT, UPDATE ON revenue_cycle.payment TO opes_app;
