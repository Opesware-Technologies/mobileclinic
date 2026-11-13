-- Pass 3A-3a: pharmacy stock as an append-only movement ledger (event-sourced per the architecture decisions) with an on_hand projection kept
-- in the same transaction. JSON scaffold tables from V4000 untouched. Source: TypeScript InventoryItem + decrementInventory/restockInventory.

CREATE TABLE orders_medication.stock_lot (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,                          -- the TypeScript inventory item id (a lot = name + batch)
    facility_id   varchar(64),
    name          varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    generic_name  varchar(200) NOT NULL,
    category      varchar(20)  NOT NULL CHECK (category IN ('antibiotic', 'analgesic', 'antimalarial', 'antidiabetic', 'antihypertensive', 'respiratory', 'supplies')),
    form          varchar(20)  NOT NULL CHECK (form IN ('tablet', 'syrup', 'injection', 'cream', 'solution', 'kit')),
    unit          varchar(40)  NOT NULL,
    min_threshold integer      NOT NULL CHECK (min_threshold >= 0),
    batch_number  varchar(80)  NOT NULL CHECK (btrim(batch_number) <> ''),
    expiry_date   date         NOT NULL,
    on_hand       integer      NOT NULL CHECK (on_hand >= 0),     -- projection of the ledger; can never go negative
    version       bigint       NOT NULL DEFAULT 1,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id)
);
-- restock matches by name (case-insensitive) + batch, as in TypeScript
CREATE UNIQUE INDEX stock_lot_name_batch_uq ON orders_medication.stock_lot (tenant_id, COALESCE(facility_id, ''), lower(name), batch_number);
CREATE INDEX stock_lot_expiry_idx ON orders_medication.stock_lot (tenant_id, expiry_date);

CREATE TABLE orders_medication.stock_movement (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            bigint GENERATED ALWAYS AS IDENTITY,
    facility_id   varchar(64),
    lot_id        varchar(120) NOT NULL,
    kind          varchar(10)  NOT NULL CHECK (kind IN ('receipt', 'dispense')),
    quantity      integer      NOT NULL CHECK (quantity <> 0),    -- signed: receipts positive, dispenses negative
    balance_after integer      NOT NULL CHECK (balance_after >= 0),
    reference     varchar(120),                                   -- e.g. the encounter id of a dispense
    reason        varchar(300),
    expired_lot   boolean      NOT NULL DEFAULT false,            -- dispensed from a lot past its expiry date (flagged, never blocked)
    actor         varchar(120) NOT NULL,
    occurred_at   timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, lot_id) REFERENCES orders_medication.stock_lot (tenant_id, id),
    CONSTRAINT stock_movement_sign CHECK ((kind = 'receipt' AND quantity > 0) OR (kind = 'dispense' AND quantity < 0))
);
CREATE INDEX stock_movement_lot_idx ON orders_medication.stock_movement (tenant_id, lot_id, id);
-- a dispense reference can touch a lot only once (database guard behind the idempotent consumer)
CREATE UNIQUE INDEX stock_movement_dispense_once ON orders_medication.stock_movement (tenant_id, lot_id, reference) WHERE kind = 'dispense';

-- Over-dispense is NOT silently clamped (TypeScript did): the missing quantity is recorded for the pharmacist.
CREATE TABLE orders_medication.stock_shortfall (
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id             varchar(120) NOT NULL,
    facility_id    varchar(64),
    lot_id         varchar(120),                                  -- null when the medication id matches no lot
    medication_ref varchar(120) NOT NULL,
    reference      varchar(120) NOT NULL,
    requested      integer      NOT NULL CHECK (requested > 0),
    deducted       integer      NOT NULL CHECK (deducted >= 0),
    missing        integer      NOT NULL CHECK (missing > 0),
    reason         varchar(300) NOT NULL,
    status         varchar(10)  NOT NULL DEFAULT 'open' CHECK (status IN ('open', 'resolved')),
    resolution     varchar(500),
    resolved_by    varchar(120),
    resolved_at    timestamptz,
    created_at     timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT stock_shortfall_math CHECK (requested = deducted + missing),
    CONSTRAINT stock_shortfall_resolved CHECK ((status = 'resolved') = (resolved_at IS NOT NULL AND resolved_by IS NOT NULL AND resolution IS NOT NULL))
);
CREATE INDEX stock_shortfall_status_idx ON orders_medication.stock_shortfall (tenant_id, status, created_at DESC);

-- Idempotent event consumption + consumer offsets.
CREATE TABLE orders_medication.processed_event (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    consumer     varchar(80)  NOT NULL,
    event_id     varchar(64)  NOT NULL,
    processed_at timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, consumer, event_id)
);
CREATE TABLE orders_medication.consumer_offset (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    consumer      varchar(80)  NOT NULL,
    last_at       timestamptz  NOT NULL,
    last_event_id varchar(64)  NOT NULL,
    PRIMARY KEY (tenant_id, consumer)
);

SELECT platform.enable_tenant_rls('orders_medication.stock_lot');
SELECT platform.enable_tenant_rls('orders_medication.stock_movement');
SELECT platform.enable_tenant_rls('orders_medication.stock_shortfall');
SELECT platform.enable_tenant_rls('orders_medication.processed_event');
SELECT platform.enable_tenant_rls('orders_medication.consumer_offset');
GRANT SELECT, INSERT, UPDATE ON orders_medication.stock_lot TO opes_app;
GRANT SELECT, INSERT ON orders_medication.stock_movement TO opes_app;                 -- append-only ledger
GRANT SELECT, INSERT, UPDATE ON orders_medication.stock_shortfall TO opes_app;        -- status/resolution only
GRANT SELECT, INSERT ON orders_medication.processed_event TO opes_app;
GRANT SELECT, INSERT, UPDATE ON orders_medication.consumer_offset TO opes_app;
