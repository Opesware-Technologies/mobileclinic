-- Module 100 clinical photography / media registry. Metadata only: the bytes live in object storage and are referenced by storage_key (no bytes in the database).
CREATE SCHEMA IF NOT EXISTS clinical_photography;
GRANT USAGE ON SCHEMA clinical_photography TO opes_app;

CREATE TABLE clinical_photography.media_asset (
    asset_id        uuid          PRIMARY KEY,
    tenant_id       varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id     varchar(64),
    patient_id      varchar(120)  NOT NULL,
    encounter_ref   varchar(200),
    media_type      varchar(10)   NOT NULL CHECK (media_type IN ('IMAGE', 'VIDEO')),
    content_type    varchar(60)   NOT NULL,
    body_site       varchar(120),
    description     varchar(1000),
    consent_ref     varchar(200)  NOT NULL CHECK (length(btrim(consent_ref)) > 0),
    consent_scope   varchar(20)   NOT NULL CHECK (consent_scope IN ('CLINICAL_RECORD', 'EDUCATION', 'PUBLICATION')),
    sha256          varchar(64)   NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    size_bytes      bigint        NOT NULL CHECK (size_bytes > 0),
    storage_key     varchar(300)  NOT NULL,
    status          varchar(10)   NOT NULL DEFAULT 'REGISTERED' CHECK (status IN ('REGISTERED', 'VERIFIED', 'RETIRED')),
    retire_reason   varchar(1000),
    captured_by     varchar(120)  NOT NULL,
    captured_at     timestamptz   NOT NULL,
    idempotency_key varchar(120)  NOT NULL,
    request_hash    varchar(64)   NOT NULL,
    version         bigint        NOT NULL DEFAULT 1,
    created_at      timestamptz   NOT NULL DEFAULT now(),
    updated_at      timestamptz   NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX media_asset_idem ON clinical_photography.media_asset (tenant_id, idempotency_key);
CREATE UNIQUE INDEX media_asset_key ON clinical_photography.media_asset (tenant_id, storage_key);
CREATE INDEX media_asset_time ON clinical_photography.media_asset (tenant_id, created_at DESC, asset_id DESC);
CREATE INDEX media_asset_patient ON clinical_photography.media_asset (tenant_id, patient_id, created_at DESC);

SELECT platform.enable_tenant_rls('clinical_photography.media_asset');
GRANT SELECT, INSERT, UPDATE ON clinical_photography.media_asset TO opes_app;
