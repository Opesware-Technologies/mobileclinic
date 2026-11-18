-- Module 81 pharmacy dispensation ingest (D1610-D1613): idempotency keys (facility::external id) and the dead-letter queue for rejected FHIR bundles. Insert-only keys; no prices, no payouts, no release of data.
CREATE TABLE research_ctms.pharmacy_ingest_key (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    external_key  varchar(300) NOT NULL CHECK (btrim(external_key) <> ''),
    facility_id   varchar(64)  NOT NULL,
    dispensation_id varchar(64) NOT NULL,
    ingested_at   timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, external_key)
);
CREATE INDEX pharmacy_ingest_key_facility_idx ON research_ctms.pharmacy_ingest_key (tenant_id, facility_id, ingested_at DESC);
SELECT platform.enable_tenant_rls('research_ctms.pharmacy_ingest_key');

CREATE TABLE research_ctms.pharmacy_ingest_dead_letter (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(64)  NOT NULL,
    facility_id varchar(64),
    received_at timestamptz  NOT NULL DEFAULT now(),
    errors      jsonb        NOT NULL CHECK (jsonb_typeof(errors) = 'array'),
    payload_digest varchar(64) NOT NULL,                       -- digest only: the rejected payload may hold identifiers and is not retained here
    status      varchar(16)  NOT NULL DEFAULT 'pending_replay' CHECK (status IN ('pending_replay', 'replayed', 'discarded')),
    version     bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX pharmacy_ingest_dead_letter_time_idx ON research_ctms.pharmacy_ingest_dead_letter (tenant_id, received_at DESC, id DESC);
SELECT platform.enable_tenant_rls('research_ctms.pharmacy_ingest_dead_letter');
