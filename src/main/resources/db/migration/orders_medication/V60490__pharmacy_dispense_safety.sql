-- C-14 pharmacy dispense safety (mobile wave W5). Nothing here defines a clinical value: codes and barcodes are entered by the clinic.
-- 1. Product identifiers: a scanned product barcode (GS1/EAN or the clinic's own label) and the drug code(s) used by the medication-safety dataset
--    (ATC / SNOMED) are linked to a stock ITEM (stock lots of one item share facility + name). No barcode -> product mapping existed on the base branch.
CREATE TABLE orders_medication.product_identifier (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    facility_id  varchar(64)  NOT NULL,
    item_name    varchar(200) NOT NULL CHECK (btrim(item_name) <> ''),
    kind         varchar(10)  NOT NULL CHECK (kind IN ('barcode', 'atc', 'snomed')),
    value        varchar(64)  NOT NULL CHECK (btrim(value) <> ''),
    created_by   varchar(120) NOT NULL,
    created_at   timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
-- one barcode names one product per facility; a drug code may be shared by several items (strengths, brands)
CREATE UNIQUE INDEX product_identifier_barcode_uq ON orders_medication.product_identifier (tenant_id, facility_id, value) WHERE kind = 'barcode';
CREATE UNIQUE INDEX product_identifier_item_uq ON orders_medication.product_identifier (tenant_id, facility_id, lower(item_name), kind, value);
CREATE INDEX product_identifier_time_idx ON orders_medication.product_identifier (tenant_id, facility_id, created_at DESC, id DESC);
CREATE INDEX product_identifier_item_idx ON orders_medication.product_identifier (tenant_id, facility_id, lower(item_name));

-- 2. Pharmacist verification overrides: every medication-safety alert shown at verification and the reason the pharmacist gave to proceed. Insert-only.
CREATE TABLE orders_medication.rx_verification_override (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    order_id      varchar(120) NOT NULL,
    order_version bigint       NOT NULL,
    facility_id   varchar(64)  NOT NULL,
    alert_key     varchar(80)  NOT NULL,
    alert_type    varchar(40)  NOT NULL,
    severity      varchar(40)  NOT NULL,
    message       varchar(1000) NOT NULL,
    dataset_id    varchar(120),
    reason        varchar(500) NOT NULL CHECK (btrim(reason) <> ''),
    actor         varchar(120) NOT NULL,
    occurred_at   timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, order_id) REFERENCES orders_medication.rx_order (tenant_id, id)
);
CREATE INDEX rx_verification_override_order_idx ON orders_medication.rx_verification_override (tenant_id, order_id, occurred_at);

-- 3. Dispensing records gain: the scan outcome, and an audited VOID (undo within a short configurable window) that points at the dispensing it reverses.
ALTER TABLE orders_medication.rx_dispensing ADD COLUMN scan_barcode varchar(64);
ALTER TABLE orders_medication.rx_dispensing ADD COLUMN scan_skipped_reason varchar(500);
ALTER TABLE orders_medication.rx_dispensing ADD COLUMN voids_dispensing_id varchar(120);
ALTER TABLE orders_medication.rx_dispensing DROP CONSTRAINT IF EXISTS rx_dispensing_kind_check;
ALTER TABLE orders_medication.rx_dispensing ADD CONSTRAINT rx_dispensing_kind_check CHECK (kind IN ('dispense', 'return', 'void'));
ALTER TABLE orders_medication.rx_dispensing ADD CONSTRAINT rx_dispensing_void_shape CHECK (kind <> 'void' OR (voids_dispensing_id IS NOT NULL AND btrim(coalesce(reason, '')) <> ''));
CREATE UNIQUE INDEX rx_dispensing_void_uq ON orders_medication.rx_dispensing (tenant_id, voids_dispensing_id) WHERE voids_dispensing_id IS NOT NULL;

SELECT platform.enable_tenant_rls('orders_medication.product_identifier');
SELECT platform.enable_tenant_rls('orders_medication.rx_verification_override');
GRANT SELECT, INSERT ON orders_medication.product_identifier TO opes_app;
GRANT SELECT, INSERT ON orders_medication.rx_verification_override TO opes_app;     -- append-only
