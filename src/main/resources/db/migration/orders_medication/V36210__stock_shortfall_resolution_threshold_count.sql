-- W2 / PR2 (owner answers Q-C8, Q-C9, Q-C10): typed shortfall resolution, per item per site minimum thresholds (UNSET until set), signed lot-level opening count.

-- 1. Shortfall resolution is typed; a note alone is never a resolution.
ALTER TABLE orders_medication.stock_shortfall ADD COLUMN resolution_type varchar(40)
    CONSTRAINT stock_shortfall_res_type_ck CHECK (resolution_type IN ('verified_receipt', 'approved_substitution_with_revised_order', 'transfer', 'unfulfilled_cancelled'));
ALTER TABLE orders_medication.stock_shortfall ADD COLUMN resolution_ref varchar(120);          -- receipt, transfer or revised order reference
ALTER TABLE orders_medication.stock_shortfall ADD COLUMN resolution_quantity integer CHECK (resolution_quantity IS NULL OR resolution_quantity > 0);
ALTER TABLE orders_medication.stock_shortfall ADD COLUMN resolution_lot_id varchar(120);       -- the lot that received the stock
ALTER TABLE orders_medication.stock_shortfall ADD COLUMN resolution_source_lot_id varchar(120); -- transfer: the lot stock left
ALTER TABLE orders_medication.stock_shortfall ADD CONSTRAINT stock_shortfall_res_shape_ck CHECK (
    resolution_type IS NULL
    OR (resolution_type IN ('verified_receipt', 'transfer') AND resolution_quantity IS NOT NULL AND resolution_lot_id IS NOT NULL AND resolution_ref IS NOT NULL
        AND (resolution_type = 'verified_receipt' OR resolution_source_lot_id IS NOT NULL))
    OR (resolution_type IN ('approved_substitution_with_revised_order', 'unfulfilled_cancelled') AND resolution_ref IS NOT NULL));

-- 2. Minimum threshold per item per site. No seeded value: no row = UNSET.
CREATE TABLE orders_medication.stock_item_threshold (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_key  varchar(64)  NOT NULL,                       -- '' for a lot without a facility
    item_key      varchar(200) NOT NULL,                       -- lower(item name)
    min_threshold integer      NOT NULL CHECK (min_threshold >= 0),
    set_by        varchar(120) NOT NULL,
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, facility_key, item_key)
);
ALTER TABLE orders_medication.stock_lot ALTER COLUMN min_threshold DROP NOT NULL;   -- legacy per-lot copy, no longer authoritative
-- clinic-entered values already on lots become the item threshold (the highest per item and site); nothing is invented
INSERT INTO orders_medication.stock_item_threshold (tenant_id, facility_key, item_key, min_threshold, set_by)
SELECT tenant_id, COALESCE(facility_id, ''), lower(name), max(min_threshold), 'migration' FROM orders_medication.stock_lot WHERE min_threshold IS NOT NULL GROUP BY 1, 2, 3;
SELECT platform.enable_tenant_rls('orders_medication.stock_item_threshold');
GRANT SELECT, INSERT, UPDATE ON orders_medication.stock_item_threshold TO opes_app;

-- 3. Signed lot-level opening count.
CREATE TABLE orders_medication.stock_count (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    facility_id varchar(64)  NOT NULL,
    counted_on  date         NOT NULL,
    status      varchar(10)  NOT NULL DEFAULT 'draft' CHECK (status IN ('draft', 'signed', 'applied')),
    created_by  varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    applied_at  timestamptz,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT stock_count_applied_ck CHECK ((status = 'applied') = (applied_at IS NOT NULL))
);
CREATE INDEX stock_count_time_idx ON orders_medication.stock_count (tenant_id, created_at DESC, id DESC);

CREATE TABLE orders_medication.stock_count_line (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    count_id          varchar(120) NOT NULL,
    line_no           integer      NOT NULL CHECK (line_no > 0),
    item_name         varchar(200) NOT NULL CHECK (btrim(item_name) <> ''),
    generic_name      varchar(200) NOT NULL,
    category          varchar(20)  NOT NULL CHECK (category IN ('antibiotic', 'analgesic', 'antimalarial', 'antidiabetic', 'antihypertensive', 'respiratory', 'supplies')),
    form              varchar(20)  NOT NULL CHECK (form IN ('tablet', 'syrup', 'injection', 'cream', 'solution', 'kit')),
    unit              varchar(40)  NOT NULL CHECK (btrim(unit) <> ''),
    batch_number      varchar(80)  NOT NULL CHECK (btrim(batch_number) <> ''),
    expiry_date       date,                                       -- null: the lot is received quarantined
    shelf             varchar(80)  NOT NULL CHECK (btrim(shelf) <> ''),
    counted_quantity  integer      NOT NULL CHECK (counted_quantity >= 0),
    expected_quantity integer      NOT NULL CHECK (expected_quantity >= 0),   -- system balance when the count was recorded (0 for a lot not yet in the ledger)
    variance          integer      NOT NULL,                                  -- counted - expected
    PRIMARY KEY (tenant_id, count_id, line_no),
    FOREIGN KEY (tenant_id, count_id) REFERENCES orders_medication.stock_count (tenant_id, id),
    CONSTRAINT stock_count_line_variance_ck CHECK (variance = counted_quantity - expected_quantity),
    CONSTRAINT stock_count_line_lot_uq UNIQUE (tenant_id, count_id, item_name, batch_number)
);

CREATE TABLE orders_medication.stock_count_signature (
    tenant_id  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    count_id   varchar(120) NOT NULL,
    signer_role varchar(20) NOT NULL CHECK (signer_role IN ('pharmacist', 'clinic_lead')),
    signer     varchar(120) NOT NULL,                              -- authenticated identity
    signed_at  timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, count_id, signer_role),
    FOREIGN KEY (tenant_id, count_id) REFERENCES orders_medication.stock_count (tenant_id, id),
    CONSTRAINT stock_count_two_people_uq UNIQUE (tenant_id, count_id, signer)   -- the two signers are two different people
);
CREATE INDEX stock_count_signature_time_idx ON orders_medication.stock_count_signature (tenant_id, signed_at DESC, count_id);

SELECT platform.enable_tenant_rls('orders_medication.stock_count');
SELECT platform.enable_tenant_rls('orders_medication.stock_count_line');
SELECT platform.enable_tenant_rls('orders_medication.stock_count_signature');
GRANT SELECT, INSERT, UPDATE ON orders_medication.stock_count TO opes_app;           -- status only
GRANT SELECT, INSERT ON orders_medication.stock_count_line TO opes_app;              -- immutable once written
GRANT SELECT, INSERT ON orders_medication.stock_count_signature TO opes_app;         -- append-only
