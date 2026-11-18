-- W4 (D1110-D1119): money rules. All VALUES stay clinic data (tariffs); this migration defines no price, limit or tolerance.
--   money_rules          per-tenant switch: enforce the price list and the mobile-money proof (absent row = the platform default, ENFORCED unless configured otherwise)
--   price_override       append-only: a supervisor (admin) accepted an off-list unit price, with a written reason
--   payment_proof        append-only: the proof captured for a manual mobile-money payment (transaction reference stays on the payment)
--   payment_reconciliation  append-only, one per payment: finance checked the merchant statement
--   refund               dual control: a requester and a DIFFERENT supervisor decide, each with a written reason
CREATE TABLE revenue_cycle.money_rules (
    tenant_id     varchar(64)  NOT NULL PRIMARY KEY REFERENCES platform.tenants (tenant_id),
    enforce_rules boolean      NOT NULL,
    updated_by    varchar(120) NOT NULL,
    updated_at    timestamptz  NOT NULL
);
CREATE TABLE revenue_cycle.price_override (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(64)  NOT NULL,
    invoice_id    varchar(120) NOT NULL,
    line_position int          NOT NULL CHECK (line_position >= 0),
    description   varchar(300) NOT NULL,
    unit_price    bigint       NOT NULL CHECK (unit_price >= 0),
    listed_price  bigint,
    reason        varchar(500) NOT NULL CHECK (btrim(reason) <> ''),
    approved_by   varchar(120) NOT NULL,
    approved_at   timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, invoice_id) REFERENCES revenue_cycle.invoice (tenant_id, id)
);
CREATE INDEX price_override_invoice_idx ON revenue_cycle.price_override (tenant_id, invoice_id, line_position);
CREATE TABLE revenue_cycle.payment_proof (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    payment_id    varchar(120) NOT NULL,
    proof         varchar(500) NOT NULL CHECK (btrim(proof) <> ''),
    captured_by   varchar(120) NOT NULL,
    captured_at   timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, payment_id),
    FOREIGN KEY (tenant_id, payment_id) REFERENCES revenue_cycle.payment (tenant_id, id)
);
CREATE TABLE revenue_cycle.payment_reconciliation (
    tenant_id           varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    payment_id          varchar(120) NOT NULL,
    statement_reference varchar(200) NOT NULL CHECK (btrim(statement_reference) <> ''),
    note                varchar(500),
    reconciled_by       varchar(120) NOT NULL,
    reconciled_at       timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, payment_id),
    FOREIGN KEY (tenant_id, payment_id) REFERENCES revenue_cycle.payment (tenant_id, id)
);
CREATE INDEX payment_reconciliation_time_idx ON revenue_cycle.payment_reconciliation (tenant_id, reconciled_at DESC);
CREATE TABLE revenue_cycle.refund (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id              varchar(64)  NOT NULL,
    facility_id     varchar(64),
    payment_id      varchar(120) NOT NULL,
    invoice_id      varchar(120) NOT NULL,
    amount          bigint       NOT NULL CHECK (amount > 0),
    reason          varchar(500) NOT NULL CHECK (btrim(reason) <> ''),
    status          varchar(10)  NOT NULL CHECK (status IN ('requested', 'approved', 'rejected')),
    requested_by    varchar(120) NOT NULL,
    requested_at    timestamptz  NOT NULL,
    decided_by      varchar(120),
    decided_at      timestamptz,
    decision_reason varchar(500),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, payment_id) REFERENCES revenue_cycle.payment (tenant_id, id),
    CHECK ((status = 'requested') = (decided_by IS NULL)),
    CHECK (decided_by IS NULL OR (decided_by <> requested_by AND btrim(coalesce(decision_reason, '')) <> ''))   -- dual control and a written decision reason, also enforced by the database
);
CREATE INDEX refund_payment_idx ON revenue_cycle.refund (tenant_id, payment_id);
CREATE INDEX refund_status_idx  ON revenue_cycle.refund (tenant_id, status, requested_at DESC, id DESC);
SELECT platform.enable_tenant_rls('revenue_cycle.money_rules');
SELECT platform.enable_tenant_rls('revenue_cycle.price_override');
SELECT platform.enable_tenant_rls('revenue_cycle.payment_proof');
SELECT platform.enable_tenant_rls('revenue_cycle.payment_reconciliation');
SELECT platform.enable_tenant_rls('revenue_cycle.refund');
GRANT SELECT, INSERT, UPDATE ON revenue_cycle.money_rules TO opes_app;
GRANT SELECT, INSERT ON revenue_cycle.price_override, revenue_cycle.payment_proof, revenue_cycle.payment_reconciliation TO opes_app;   -- append-only
GRANT SELECT, INSERT, UPDATE ON revenue_cycle.refund TO opes_app;   -- only the one decision update (requested -> approved|rejected)
