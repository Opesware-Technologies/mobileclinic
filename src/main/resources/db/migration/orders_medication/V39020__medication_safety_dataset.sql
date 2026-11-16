-- Medication safety engine: the clinic-imported interaction / allergy / class / dose / renal dataset (standard interchange shape, codes RxNorm / ATC / UNII / SNOMED CT).
-- No pharmacology is seeded: the table is empty until the clinic imports a licensed dataset. Versions are append-only; at most one is active per tenant.
CREATE TABLE orders_medication.safety_dataset (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id               varchar(64)  NOT NULL,
    version          integer      NOT NULL CHECK (version > 0),
    source           varchar(200) NOT NULL CHECK (btrim(source) <> ''),
    source_version   varchar(120) NOT NULL CHECK (btrim(source_version) <> ''),
    licence          varchar(300) NOT NULL CHECK (btrim(licence) <> ''),
    content          jsonb        NOT NULL CHECK (jsonb_typeof(content) = 'object'),
    content_sha256   varchar(64)  NOT NULL,
    entry_count      integer      NOT NULL CHECK (entry_count > 0),
    idempotency_key  varchar(200) NOT NULL,
    active           boolean      NOT NULL,
    imported_by      varchar(120) NOT NULL,
    imported_at      timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE UNIQUE INDEX safety_dataset_version_uq ON orders_medication.safety_dataset (tenant_id, version);
CREATE UNIQUE INDEX safety_dataset_idem_uq ON orders_medication.safety_dataset (tenant_id, idempotency_key);
CREATE UNIQUE INDEX safety_dataset_active_uq ON orders_medication.safety_dataset (tenant_id) WHERE active;
SELECT platform.enable_tenant_rls('orders_medication.safety_dataset');
GRANT SELECT, INSERT, UPDATE ON orders_medication.safety_dataset TO opes_app;   -- UPDATE only flips active; content is never rewritten, rows never deleted
