-- W1 prescription lifecycle (D1014-D1024; owner answer Q-C7). A prescription ORDER is linked to the consultation (encounter) and moves
--   ordered -> pharmacist_verified -> partially_dispensed | dispensed        or cancelled; a pharmacist's rejection (state rejected) returns it to the prescriber, who amends it back to ordered.
-- Dispensing and returns are insert-only records; stock is moved ONLY by a confirmed dispensing (or an audited return), never when the consultation is saved.
-- Nothing here defines a dose, price or clinical rule. The generic JSON tables (V4000: prescriptions, medication_orders) stay untouched; RxLegacyMigrationService maps them with provenance.
CREATE TABLE orders_medication.rx_order (
    tenant_id                 varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                        varchar(120) NOT NULL,
    facility_id               varchar(64)  NOT NULL,
    patient_id                varchar(120) NOT NULL,
    encounter_id              varchar(120) NOT NULL,          -- the consultation this prescription belongs to
    state                     varchar(20)  NOT NULL CHECK (state IN ('ordered', 'pharmacist_verified', 'partially_dispensed', 'dispensed', 'cancelled', 'rejected')),
    origin                    varchar(30)  NOT NULL DEFAULT 'native' CHECK (origin IN ('native', 'legacy_prescriptions', 'legacy_medication_orders')),
    prescriber_id             varchar(120),
    prescriber_licence_number varchar(80),
    signature_ref             varchar(300),
    verified_by               varchar(120),
    verified_at               timestamptz,
    reject_reason             varchar(500),
    cancel_reason             varchar(500),
    legacy_ref                varchar(120),                   -- id of the old record (provenance); unique per origin so a re-run adds nothing
    migrated_at               timestamptz,
    created_by                varchar(120) NOT NULL,
    created_at                timestamptz  NOT NULL,
    updated_at                timestamptz  NOT NULL,
    version                   bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK (origin <> 'native' OR (prescriber_id IS NOT NULL AND btrim(coalesce(prescriber_licence_number, '')) <> '' AND btrim(coalesce(signature_ref, '')) <> '')),
    CHECK (origin <> 'native' OR state NOT IN ('pharmacist_verified', 'partially_dispensed', 'dispensed') OR (verified_by IS NOT NULL AND verified_at IS NOT NULL)),
    CHECK (origin = 'native' OR (legacy_ref IS NOT NULL AND migrated_at IS NOT NULL AND state = 'dispensed')),   -- imported history is a closed record: never actionable again
    CHECK (state <> 'rejected' OR btrim(coalesce(reject_reason, '')) <> ''),
    CHECK (state <> 'cancelled' OR btrim(coalesce(cancel_reason, '')) <> '')
);
CREATE INDEX rx_order_page_idx ON orders_medication.rx_order (tenant_id, facility_id, state, created_at DESC, id DESC);
CREATE INDEX rx_order_encounter_idx ON orders_medication.rx_order (tenant_id, encounter_id);
CREATE INDEX rx_order_patient_idx ON orders_medication.rx_order (tenant_id, patient_id, created_at DESC, id DESC);
CREATE UNIQUE INDEX rx_order_legacy_uq ON orders_medication.rx_order (tenant_id, origin, legacy_ref) WHERE legacy_ref IS NOT NULL;

CREATE TABLE orders_medication.rx_order_line (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    order_id          varchar(120) NOT NULL,
    line_no           integer      NOT NULL CHECK (line_no >= 0),
    medication_id     varchar(120) NOT NULL CHECK (btrim(medication_id) <> ''),
    medication_name   varchar(200) NOT NULL CHECK (btrim(medication_name) <> ''),
    dosage            varchar(200) NOT NULL,
    frequency         varchar(200) NOT NULL,
    duration_days     integer      NOT NULL CHECK (duration_days >= 0),
    quantity_ordered  integer      NOT NULL CHECK (quantity_ordered > 0),
    quantity_dispensed integer     NOT NULL DEFAULT 0,          -- projection of the dispensing records, kept in the same transaction
    quantity_returned integer      NOT NULL DEFAULT 0,
    instructions      varchar(500) NOT NULL DEFAULT '',
    PRIMARY KEY (tenant_id, order_id, line_no),
    FOREIGN KEY (tenant_id, order_id) REFERENCES orders_medication.rx_order (tenant_id, id),
    CHECK (quantity_dispensed >= 0 AND quantity_dispensed <= quantity_ordered),
    CHECK (quantity_returned >= 0 AND quantity_returned <= quantity_dispensed)
);
CREATE INDEX rx_order_line_med_idx ON orders_medication.rx_order_line (tenant_id, medication_id);

-- every amendment keeps the earlier version of the lines (insert-only)
CREATE TABLE orders_medication.rx_order_revision (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    order_id    varchar(120) NOT NULL,
    revision    integer      NOT NULL CHECK (revision >= 1),
    snapshot    jsonb        NOT NULL,
    changed_by  varchar(120) NOT NULL,
    changed_at  timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, order_id, revision),
    FOREIGN KEY (tenant_id, order_id) REFERENCES orders_medication.rx_order (tenant_id, id)
);

-- the dispensing record (kind dispense) and the audited return (kind return); insert-only
CREATE TABLE orders_medication.rx_dispensing (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    order_id     varchar(120) NOT NULL,
    line_no      integer      NOT NULL,
    facility_id  varchar(64)  NOT NULL,
    kind         varchar(10)  NOT NULL CHECK (kind IN ('dispense', 'return')),
    quantity     integer      NOT NULL CHECK (quantity > 0),        -- the quantity ACTUALLY supplied (or returned)
    requested    integer      NOT NULL CHECK (requested > 0),       -- what the pharmacist asked for; quantity < requested when stock ran short
    lot_id       varchar(120),
    stock_ref    varchar(160) NOT NULL,                             -- the ledger reference of the stock movement
    billing_ref  varchar(160),                                      -- the source key of the invoice line; unique = the double-billing guard
    reason       varchar(500),
    actor        varchar(120) NOT NULL,
    occurred_at  timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, order_id, line_no) REFERENCES orders_medication.rx_order_line (tenant_id, order_id, line_no),
    CHECK (kind <> 'return' OR btrim(coalesce(reason, '')) <> '')
);
CREATE INDEX rx_dispensing_order_idx ON orders_medication.rx_dispensing (tenant_id, order_id, occurred_at, id);
CREATE UNIQUE INDEX rx_dispensing_billing_uq ON orders_medication.rx_dispensing (tenant_id, billing_ref) WHERE billing_ref IS NOT NULL;
CREATE UNIQUE INDEX rx_dispensing_stock_uq ON orders_medication.rx_dispensing (tenant_id, stock_ref, line_no);

SELECT platform.enable_tenant_rls('orders_medication.rx_order');
SELECT platform.enable_tenant_rls('orders_medication.rx_order_line');
SELECT platform.enable_tenant_rls('orders_medication.rx_order_revision');
SELECT platform.enable_tenant_rls('orders_medication.rx_dispensing');
GRANT SELECT, INSERT, UPDATE ON orders_medication.rx_order TO opes_app;                  -- state moves; never deleted
GRANT SELECT, INSERT, UPDATE, DELETE ON orders_medication.rx_order_line TO opes_app;     -- lines are replaced by an amendment (the earlier version is kept in rx_order_revision)
GRANT SELECT, INSERT ON orders_medication.rx_order_revision TO opes_app;                 -- append-only
GRANT SELECT, INSERT ON orders_medication.rx_dispensing TO opes_app;                     -- append-only
