-- C-14 (mobile wave W5): reversal of an automatic charge line when a dispensing is voided within the short undo window.
-- Invoice lines are insert-only, so a reversal is an append-only row here plus an adjustment of the invoice (discount += amount; total and balance -= amount) in the SAME
-- transaction as the stock return. Only an invoice that can still change (draft, unpaid, partial) with enough balance is adjusted; a paid invoice needs a credit note.
CREATE TABLE revenue_cycle.charge_reversal (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    reversal_key  varchar(200) NOT NULL CHECK (btrim(reversal_key) <> ''),
    source_key    varchar(200) NOT NULL,
    facility_id   varchar(64),
    invoice_id    varchar(120) NOT NULL,
    line_position smallint     NOT NULL,
    amount        bigint       NOT NULL CHECK (amount >= 0),
    reason        varchar(500) NOT NULL CHECK (btrim(reason) <> ''),
    actor         varchar(120) NOT NULL,
    reversed_at   timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, reversal_key),
    FOREIGN KEY (tenant_id, source_key) REFERENCES revenue_cycle.charge_posting (tenant_id, source_key),
    FOREIGN KEY (tenant_id, invoice_id) REFERENCES revenue_cycle.invoice (tenant_id, id)
);
CREATE UNIQUE INDEX charge_reversal_source_uq ON revenue_cycle.charge_reversal (tenant_id, source_key);   -- a charge is reversed at most once
SELECT platform.enable_tenant_rls('revenue_cycle.charge_reversal');
GRANT SELECT, INSERT ON revenue_cycle.charge_reversal TO opes_app;
