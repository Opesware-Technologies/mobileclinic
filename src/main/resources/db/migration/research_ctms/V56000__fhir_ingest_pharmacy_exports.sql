-- Module 86 FHIR R4 ingest with dead-letter queue and replay (BR-021, D1650) and module 81 pharmacy category exports (D1651-D1655).
-- Ingested dispensations hold only what a de-identified record needs (no patient name, phone or address line). The dead-letter queue keeps the rejected payload so it can be replayed once corrected
-- (it may contain identifiers: it is tenant-scoped by forced RLS, is never returned by the API and is cleared when the entry is replayed or dismissed).

CREATE TABLE research_ctms.fhir_dispensation (
    tenant_id             varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id                    varchar(64)   NOT NULL,
    facility_id           varchar(64)   NOT NULL,
    external_key          varchar(300)  CHECK (external_key IS NULL OR btrim(external_key) <> ''),
    patient_ref           varchar(120)  NOT NULL CHECK (btrim(patient_ref) <> ''),
    date_of_birth         varchar(10),
    gender                varchar(10)   NOT NULL CHECK (gender IN ('male', 'female', 'other')),
    region                varchar(80),
    medication_name       varchar(300)  NOT NULL,
    generic_name          varchar(300)  NOT NULL,
    atc_code              varchar(20)   NOT NULL,
    drug_category         varchar(30)   NOT NULL,
    dosage_text           varchar(300),
    quantity              numeric(12,3) NOT NULL CHECK (quantity > 0),
    unit                  varchar(40),
    days_supply           integer       CHECK (days_supply IS NULL OR days_supply >= 0),
    indication_icd10      varchar(20),
    indication_description varchar(300),
    ingested_by           varchar(120)  NOT NULL,
    ingested_at           timestamptz   NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
-- idempotent de-duplication: a dispense with an id is ingested once per facility (D1650)
CREATE UNIQUE INDEX fhir_dispensation_external_key_uq ON research_ctms.fhir_dispensation (tenant_id, external_key) WHERE external_key IS NOT NULL;
CREATE INDEX fhir_dispensation_time_idx ON research_ctms.fhir_dispensation (tenant_id, facility_id, ingested_at DESC, id DESC);
CREATE INDEX fhir_dispensation_tenant_time_idx ON research_ctms.fhir_dispensation (tenant_id, ingested_at DESC, id DESC);
SELECT platform.enable_tenant_rls('research_ctms.fhir_dispensation');
GRANT SELECT, INSERT ON research_ctms.fhir_dispensation TO opes_app;      -- append-only: no UPDATE, no DELETE

CREATE TABLE research_ctms.fhir_dead_letter (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(64)  NOT NULL,
    facility_id   varchar(64)  NOT NULL,
    received_at   timestamptz  NOT NULL,
    source_actor  varchar(120) NOT NULL,
    errors        jsonb        NOT NULL CHECK (jsonb_typeof(errors) = 'array' AND jsonb_array_length(errors) > 0),
    payload_bytes integer      NOT NULL CHECK (payload_bytes >= 0),
    raw_payload   jsonb,
    status        varchar(16)  NOT NULL DEFAULT 'pending_replay' CHECK (status IN ('pending_replay', 'replayed', 'dismissed')),
    resolved_at   timestamptz,
    resolved_by   varchar(120),
    version       bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT fhir_dead_letter_payload_cleared CHECK (status = 'pending_replay' OR raw_payload IS NULL),
    CONSTRAINT fhir_dead_letter_resolved CHECK ((status = 'pending_replay') = (resolved_at IS NULL))
);
CREATE INDEX fhir_dead_letter_time_idx ON research_ctms.fhir_dead_letter (tenant_id, received_at DESC, id DESC);
CREATE INDEX fhir_dead_letter_status_idx ON research_ctms.fhir_dead_letter (tenant_id, status, received_at DESC);
SELECT platform.enable_tenant_rls('research_ctms.fhir_dead_letter');
GRANT SELECT, INSERT, UPDATE ON research_ctms.fhir_dead_letter TO opes_app;      -- no DELETE

-- Pharmacy category export jobs (artefact record only, D139: no download, no release). The job runs in one transaction, so it is only ever stored as completed or failed.
CREATE TABLE research_ctms.pharmacy_export_job (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(64)  NOT NULL,
    category           varchar(40)  NOT NULL CHECK (category IN ('drug_betterment_pharmacology', 'epidemiological_surveillance')),
    protocol_id        varchar(120) NOT NULL CHECK (btrim(protocol_id) <> ''),
    salt_key_version   integer      NOT NULL CHECK (salt_key_version >= 1),
    intended_use       varchar(300) NOT NULL CHECK (btrim(intended_use) <> ''),
    k_threshold        integer      NOT NULL CHECK (k_threshold >= 5),
    requested_facility_ids jsonb    NOT NULL CHECK (jsonb_typeof(requested_facility_ids) = 'array' AND jsonb_array_length(requested_facility_ids) > 0),
    included_facility_ids  jsonb    NOT NULL CHECK (jsonb_typeof(included_facility_ids) = 'array'),
    excluded_facility_ids  jsonb    NOT NULL CHECK (jsonb_typeof(excluded_facility_ids) = 'array'),
    requested_by_actor varchar(120) NOT NULL,
    requested_at       timestamptz  NOT NULL,
    status             varchar(10)  NOT NULL CHECK (status IN ('completed', 'failed')),
    error_code         varchar(40),
    error_message      varchar(500),
    record_count       bigint       NOT NULL DEFAULT 0 CHECK (record_count >= 0),
    source_record_count bigint      NOT NULL DEFAULT 0 CHECK (source_record_count >= 0),
    removed_by_k_anonymity bigint   NOT NULL DEFAULT 0 CHECK (removed_by_k_anonymity >= 0),
    checksum_sha256    char(64),
    byte_size          bigint,
    payload            text,
    zero_phi_attested  boolean      NOT NULL DEFAULT false,
    certificate_id     varchar(40),
    scrubbing_log_id   varchar(40),
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, scrubbing_log_id) REFERENCES research_ctms.scrubbing_log (tenant_id, log_id),
    CONSTRAINT pharmacy_export_failed_has_code CHECK ((status = 'failed') = (error_code IS NOT NULL)),
    CONSTRAINT pharmacy_export_completed_has_payload CHECK (status = 'failed' OR (payload IS NOT NULL AND checksum_sha256 IS NOT NULL AND byte_size IS NOT NULL AND scrubbing_log_id IS NOT NULL AND certificate_id IS NOT NULL)),
    CONSTRAINT pharmacy_export_failed_no_payload CHECK (status = 'completed' OR (payload IS NULL AND zero_phi_attested = false)),
    CONSTRAINT pharmacy_export_checksum CHECK (payload IS NULL OR checksum_sha256 = encode(sha256(convert_to(payload, 'UTF8')), 'hex')),
    CONSTRAINT pharmacy_export_bytes CHECK (payload IS NULL OR byte_size = octet_length(convert_to(payload, 'UTF8'))),
    CONSTRAINT pharmacy_export_counts CHECK (source_record_count >= record_count)
);
CREATE INDEX pharmacy_export_job_time_idx ON research_ctms.pharmacy_export_job (tenant_id, requested_at DESC, id DESC);

CREATE FUNCTION research_ctms.pharmacy_export_job_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'pharmacy export jobs are append-only' USING ERRCODE = '42501';
END $$;
CREATE TRIGGER pharmacy_export_job_guard BEFORE UPDATE OR DELETE ON research_ctms.pharmacy_export_job FOR EACH ROW EXECUTE FUNCTION research_ctms.pharmacy_export_job_guard();
SELECT platform.enable_tenant_rls('research_ctms.pharmacy_export_job');
GRANT SELECT, INSERT ON research_ctms.pharmacy_export_job TO opes_app;      -- append-only: no UPDATE, no DELETE
