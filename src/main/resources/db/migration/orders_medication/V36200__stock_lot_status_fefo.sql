-- W2 / PR1 (owner answers Q-C8, Q-C9): FEFO dispensing and typed lot status.
-- * stock_lot.status (available | quarantined | recalled | expired); a lot with no expiry date is quarantined, never available.
-- * every status change is an append-only event (who, why, from, to); only the pharmacist role may change a status (service rule, audited).
-- * a dispense from a lot that is not the first-expiring valid lot of its item carries the pharmacist's authorisation and reason on the ledger row.

ALTER TABLE orders_medication.stock_lot ADD COLUMN status varchar(12) NOT NULL DEFAULT 'available'
    CONSTRAINT stock_lot_status_ck CHECK (status IN ('available', 'quarantined', 'recalled', 'expired'));
ALTER TABLE orders_medication.stock_lot ALTER COLUMN expiry_date DROP NOT NULL;
ALTER TABLE orders_medication.stock_lot ADD CONSTRAINT stock_lot_available_has_expiry CHECK (status <> 'available' OR expiry_date IS NOT NULL);

-- FEFO page order: earliest expiry first, a lot without an expiry date last.
CREATE INDEX stock_lot_fefo_null_last_idx ON orders_medication.stock_lot (tenant_id, (COALESCE(expiry_date, DATE '9999-12-31')), id);
-- candidate lookup of one item at one site
CREATE INDEX stock_lot_item_idx ON orders_medication.stock_lot (tenant_id, COALESCE(facility_id, ''), lower(name), expiry_date);

ALTER TABLE orders_medication.stock_movement ADD COLUMN fefo_recommended_lot varchar(120);
ALTER TABLE orders_medication.stock_movement ADD COLUMN fefo_override_reason varchar(500);
ALTER TABLE orders_medication.stock_movement ADD COLUMN fefo_authorised_by varchar(120);
ALTER TABLE orders_medication.stock_movement ADD CONSTRAINT stock_movement_fefo_override_ck CHECK (
    (fefo_override_reason IS NULL AND fefo_authorised_by IS NULL)
    OR (btrim(fefo_override_reason) <> '' AND btrim(fefo_authorised_by) <> '' AND kind = 'dispense'));

CREATE TABLE orders_medication.stock_lot_status_event (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           bigint GENERATED ALWAYS AS IDENTITY,
    facility_id  varchar(64),
    lot_id       varchar(120) NOT NULL,
    from_status  varchar(12)  NOT NULL CHECK (from_status IN ('available', 'quarantined', 'recalled', 'expired')),
    to_status    varchar(12)  NOT NULL CHECK (to_status IN ('available', 'quarantined', 'recalled', 'expired')),
    reason       varchar(500) NOT NULL CHECK (btrim(reason) <> ''),
    expiry_date  date,                                            -- the expiry date confirmed or set at this review, when any
    actor        varchar(120) NOT NULL,
    occurred_at  timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, lot_id) REFERENCES orders_medication.stock_lot (tenant_id, id),
    CONSTRAINT stock_lot_status_event_moves CHECK (from_status <> to_status)
);
CREATE INDEX stock_lot_status_event_lot_idx ON orders_medication.stock_lot_status_event (tenant_id, lot_id, id);
CREATE INDEX stock_lot_status_event_time_idx ON orders_medication.stock_lot_status_event (tenant_id, occurred_at DESC, id DESC);

SELECT platform.enable_tenant_rls('orders_medication.stock_lot_status_event');
GRANT SELECT, INSERT ON orders_medication.stock_lot_status_event TO opes_app;   -- append-only
