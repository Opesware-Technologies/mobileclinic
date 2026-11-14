-- Workflow automation (D370-D389): automatic charge lines on the open invoice priced from the clinic-configured tariff, and the clinic's own service catalogues.
-- No price, tariff code or catalogue item is seeded: a charge without a configured tariff is stored as an UNPRICED line (unit price 0, flagged) for the cashier to price.

ALTER TABLE revenue_cycle.invoice_line ADD COLUMN unpriced    boolean      NOT NULL DEFAULT false;
ALTER TABLE revenue_cycle.invoice_line ADD COLUMN tariff_code varchar(60);
ALTER TABLE revenue_cycle.invoice_line ADD COLUMN source_key  varchar(200);
ALTER TABLE revenue_cycle.invoice_line ADD CONSTRAINT invoice_line_unpriced_zero CHECK (NOT unpriced OR unit_price = 0);

-- One row per business event that produced a charge: the primary key is the replay guard (a replayed event can never add a second line).
CREATE TABLE revenue_cycle.charge_posting (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    source_key    varchar(200) NOT NULL CHECK (btrim(source_key) <> ''),
    facility_id   varchar(64),
    patient_id    varchar(120) NOT NULL,
    invoice_id    varchar(120) NOT NULL,
    line_position smallint     NOT NULL,
    kind          varchar(15)  NOT NULL,
    unpriced      boolean      NOT NULL,
    posted_at     timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, source_key),
    FOREIGN KEY (tenant_id, invoice_id) REFERENCES revenue_cycle.invoice (tenant_id, id)
);
CREATE INDEX charge_posting_invoice_idx ON revenue_cycle.charge_posting (tenant_id, invoice_id);

-- The clinic's own catalogue of billable/orderable things. A catalogue item points at a tariff by its tariff code (the clinic-configured price list).
CREATE TABLE revenue_cycle.catalogue_item (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    kind        varchar(15)  NOT NULL CHECK (kind IN ('medication', 'lab_test', 'imaging', 'service', 'bed')),
    code        varchar(60)  NOT NULL CHECK (btrim(code) <> ''),
    name        varchar(300) NOT NULL CHECK (btrim(name) <> ''),
    tariff_code varchar(60),
    active      boolean      NOT NULL DEFAULT true,
    created_by_actor varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL,
    updated_at  timestamptz  NOT NULL,
    version     bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE UNIQUE INDEX catalogue_item_code_uq ON revenue_cycle.catalogue_item (tenant_id, kind, lower(code));
CREATE INDEX catalogue_item_name_idx ON revenue_cycle.catalogue_item (tenant_id, kind, lower(name));

SELECT platform.enable_tenant_rls('revenue_cycle.charge_posting');
SELECT platform.enable_tenant_rls('revenue_cycle.catalogue_item');
GRANT SELECT, INSERT ON revenue_cycle.charge_posting TO opes_app;               -- financial trail: never edited or deleted
GRANT SELECT, INSERT, UPDATE ON revenue_cycle.catalogue_item TO opes_app;       -- deactivated, never deleted
