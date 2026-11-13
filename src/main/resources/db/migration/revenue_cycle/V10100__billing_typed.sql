-- Pass 3C-1: typed invoices, lines and payments (expand step; JSON scaffold tables from V10000 untouched).
-- Source: TypeScript BillingInvoice/InvoiceLine/PaymentTransaction (types/index.ts:360-400), createInvoice/recordPayment (offlineSqlEngine.ts:3282-3315).
-- Money is whole XAF (bigint): XAF has no minor unit; TypeScript used floating point numbers.

CREATE TABLE revenue_cycle.sequence_counter (
    tenant_id   varchar(64) NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id varchar(64) NOT NULL DEFAULT '',
    name        varchar(30) NOT NULL,
    year        integer     NOT NULL,
    next_value  bigint      NOT NULL CHECK (next_value >= 0),
    PRIMARY KEY (tenant_id, facility_id, name, year)
);

CREATE TABLE revenue_cycle.invoice (
    tenant_id           varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                  varchar(120) NOT NULL,
    facility_id         varchar(64),
    invoice_number      varchar(40)  NOT NULL,
    patient_id          varchar(120) NOT NULL,
    patient_name        varchar(200) NOT NULL,
    issued_at           timestamptz  NOT NULL,
    due_date            date         NOT NULL,
    status              varchar(10)  NOT NULL CHECK (status IN ('draft', 'unpaid', 'partial', 'paid', 'void')),
    subtotal            bigint       NOT NULL CHECK (subtotal >= 0),
    tax                 bigint       NOT NULL CHECK (tax >= 0),
    discount            bigint       NOT NULL CHECK (discount >= 0),
    total_amount        bigint       NOT NULL CHECK (total_amount >= 0),
    balance_due         bigint       NOT NULL CHECK (balance_due >= 0),
    insurance_policy_id varchar(120),
    created_by_actor    varchar(120) NOT NULL,
    version             bigint       NOT NULL DEFAULT 1,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT invoice_total_consistent CHECK (total_amount = subtotal + tax - discount),
    CONSTRAINT invoice_balance_le_total CHECK (balance_due <= total_amount),
    CONSTRAINT invoice_paid_consistent CHECK (status <> 'paid' OR balance_due = 0)
);
CREATE UNIQUE INDEX invoice_number_uq ON revenue_cycle.invoice (tenant_id, COALESCE(facility_id, ''), invoice_number);
CREATE INDEX invoice_patient_idx ON revenue_cycle.invoice (tenant_id, patient_id, issued_at DESC);
CREATE INDEX invoice_status_idx ON revenue_cycle.invoice (tenant_id, status, issued_at DESC);

CREATE TABLE revenue_cycle.invoice_line (
    tenant_id   varchar(64)  NOT NULL,
    invoice_id  varchar(120) NOT NULL,
    position    smallint     NOT NULL CHECK (position >= 0),
    facility_id varchar(64),
    description varchar(300) NOT NULL CHECK (btrim(description) <> ''),
    quantity    integer      NOT NULL CHECK (quantity > 0),
    unit_price  bigint       NOT NULL CHECK (unit_price >= 0),
    total       bigint       NOT NULL CHECK (total = quantity * unit_price),
    category    varchar(15)  NOT NULL CHECK (category IN ('consultation', 'lab', 'pharmacy', 'ward', 'bed', 'procedure')),
    PRIMARY KEY (tenant_id, invoice_id, position),
    FOREIGN KEY (tenant_id, invoice_id) REFERENCES revenue_cycle.invoice (tenant_id, id)
);

CREATE TABLE revenue_cycle.payment (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id               varchar(120) NOT NULL,
    facility_id      varchar(64),
    payment_number   varchar(40)  NOT NULL,
    invoice_id       varchar(120) NOT NULL,
    amount           bigint       NOT NULL CHECK (amount > 0),
    method           varchar(15)  NOT NULL CHECK (method IN ('cash', 'mobile_money', 'insurance', 'bank_transfer')),
    provider         varchar(60),
    reference        varchar(120) NOT NULL DEFAULT '',
    paid_at          timestamptz  NOT NULL,
    recorded_by_actor varchar(120) NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, invoice_id) REFERENCES revenue_cycle.invoice (tenant_id, id)
);
CREATE UNIQUE INDEX payment_number_uq ON revenue_cycle.payment (tenant_id, COALESCE(facility_id, ''), payment_number);
-- the same external reference (mobile-money transaction id etc.) cannot be recorded twice
CREATE UNIQUE INDEX payment_reference_uq ON revenue_cycle.payment (tenant_id, method, COALESCE(provider, ''), reference) WHERE reference <> '' AND method <> 'cash';
CREATE INDEX payment_invoice_idx ON revenue_cycle.payment (tenant_id, invoice_id, paid_at DESC);

SELECT platform.enable_tenant_rls('revenue_cycle.sequence_counter');
SELECT platform.enable_tenant_rls('revenue_cycle.invoice');
SELECT platform.enable_tenant_rls('revenue_cycle.invoice_line');
SELECT platform.enable_tenant_rls('revenue_cycle.payment');
GRANT SELECT, INSERT, UPDATE ON revenue_cycle.sequence_counter TO opes_app;
GRANT SELECT, INSERT, UPDATE ON revenue_cycle.invoice TO opes_app;
GRANT SELECT, INSERT ON revenue_cycle.invoice_line TO opes_app;               -- lines are fixed once issued
GRANT SELECT, INSERT ON revenue_cycle.payment TO opes_app;                    -- financial records are never edited or deleted
