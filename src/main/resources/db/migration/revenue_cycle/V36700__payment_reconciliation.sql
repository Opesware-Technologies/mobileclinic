-- Payment reconciliation: the clinic records the merchant-statement reference it matched (or could not match) against a payment. No provider calls; clinic-entered only.
-- Append-only (payments themselves stay immutable): a correction is a newer row; the newest row per payment is its current reconciliation.
CREATE TABLE revenue_cycle.payment_reconciliation (
    tenant_id           varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                  varchar(120) NOT NULL,
    facility_id         varchar(64),
    payment_id          varchar(120) NOT NULL,
    status              varchar(15)  NOT NULL CHECK (status IN ('matched', 'mismatch')),
    statement_reference varchar(120),
    note                varchar(500),
    reconciled_at       timestamptz  NOT NULL,
    reconciled_by       varchar(120) NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, payment_id) REFERENCES revenue_cycle.payment (tenant_id, id)
);
CREATE INDEX payment_reconciliation_payment_idx ON revenue_cycle.payment_reconciliation (tenant_id, payment_id, reconciled_at DESC);
SELECT platform.enable_tenant_rls('revenue_cycle.payment_reconciliation');
GRANT SELECT, INSERT ON revenue_cycle.payment_reconciliation TO opes_app;   -- append-only
