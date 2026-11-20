-- eMAR bedside safety (mobile audit C-01, C-02, C-04, C-07).
-- C-01: product barcode -> drug mapping (GS1 GTIN or the clinic's own unit-dose code). The server resolves what was scanned; a mismatch is a hard stop.
-- C-02: how the patient was identified (wristband scan, or a manual override that needs a reason and is audited).
-- C-04: allergy override reason when the server raised an allergy warning.
-- C-07: second checker authenticated with their own PIN on the device -> one-time, short-lived witness token bound to the task and the giver.
CREATE TABLE orders_medication.emar_product_barcode (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    barcode     varchar(80)  NOT NULL CHECK (barcode = btrim(barcode) AND barcode <> ''),
    drug_code   varchar(120) NOT NULL CHECK (btrim(drug_code) <> ''),
    label       varchar(200) NOT NULL,
    lot_number  varchar(40),
    expiry      date,
    created_by  varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, barcode),
    UNIQUE (tenant_id, id)
);
CREATE INDEX emar_product_barcode_drug_idx ON orders_medication.emar_product_barcode (tenant_id, drug_code, barcode);
CREATE INDEX emar_product_barcode_tenant_created_idx ON orders_medication.emar_product_barcode (tenant_id, created_at DESC);

ALTER TABLE orders_medication.emar_administration
    ADD COLUMN patient_id_method   varchar(20) CHECK (patient_id_method IN ('wristband_scan', 'manual_override')),
    ADD COLUMN patient_id_reason   varchar(300),
    ADD COLUMN identity_confirmed  boolean,
    ADD COLUMN product_id_method   varchar(20) CHECK (product_id_method IN ('barcode_scan', 'manual_override')),
    ADD COLUMN product_id_reason   varchar(300),
    ADD COLUMN product_barcode     varchar(80),
    ADD COLUMN product_lot         varchar(40),
    ADD COLUMN allergy_override_reason varchar(300),
    ADD COLUMN second_check_method varchar(20) CHECK (second_check_method IN ('witness_pin')),
    ADD CONSTRAINT emar_manual_patient_reason CHECK (patient_id_method IS DISTINCT FROM 'manual_override' OR patient_id_reason IS NOT NULL),
    ADD CONSTRAINT emar_manual_product_reason CHECK (product_id_method IS DISTINCT FROM 'manual_override' OR product_id_reason IS NOT NULL);

CREATE TABLE orders_medication.emar_witness_pin (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    subject_id      varchar(120) NOT NULL,
    pin_hash        varchar(200) NOT NULL,
    failed_attempts int          NOT NULL DEFAULT 0 CHECK (failed_attempts >= 0),
    locked_until    timestamptz,
    updated_at      timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, subject_id)
);
CREATE INDEX emar_witness_pin_tenant_updated_idx ON orders_medication.emar_witness_pin (tenant_id, updated_at DESC);

CREATE TABLE orders_medication.emar_witness_token (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    token_hash  varchar(64)  NOT NULL,
    task_id     varchar(120) NOT NULL,
    witness_id  varchar(120) NOT NULL,
    giver_id    varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL,
    expires_at  timestamptz  NOT NULL,
    used_at     timestamptz,
    PRIMARY KEY (tenant_id, token_hash),
    FOREIGN KEY (tenant_id, task_id) REFERENCES orders_medication.emar_administration (tenant_id, id),
    CONSTRAINT emar_witness_differs CHECK (witness_id <> giver_id)
);
CREATE INDEX emar_witness_token_task_idx ON orders_medication.emar_witness_token (tenant_id, task_id, created_at DESC);

SELECT platform.enable_tenant_rls('orders_medication.emar_product_barcode');
SELECT platform.enable_tenant_rls('orders_medication.emar_witness_pin');
SELECT platform.enable_tenant_rls('orders_medication.emar_witness_token');
GRANT SELECT, INSERT, DELETE ON orders_medication.emar_product_barcode TO opes_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON orders_medication.emar_witness_pin TO opes_app;
GRANT SELECT, INSERT, UPDATE ON orders_medication.emar_witness_token TO opes_app;
