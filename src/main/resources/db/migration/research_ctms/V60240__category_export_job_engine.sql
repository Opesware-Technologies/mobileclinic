-- Asynchronous category export job engine (flag api.export_jobs, default OFF). Ports the TypeScript /api/exports/jobs worker, /api/exports/generate and the
-- signed download of server.ts onto PostgreSQL. Differences from the TypeScript (defects there): thresholds are clinic CONFIGURATION with no default (the
-- TypeScript defaulted k = 5 and an IRB protocol), jobs expire and lose their payload, jobs can be cancelled, and the download reference is short-lived and bound
-- to the requester (the TypeScript token never expired). Nothing identified is stored: payloads are de-identified before insert and scanned for residual identifiers.

-- Clinic privacy configuration. No row = the export refuses (409 PRIVACY_CONFIG_UNSET). k >= 5 is the module-wide minimum already enforced by KAnonymity.MIN_K;
-- the small-cell threshold applies to every aggregate count in the payload metadata. Neither value is defaulted anywhere.
CREATE TABLE research_ctms.export_privacy_config (
    tenant_id             varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    k_threshold           integer      NOT NULL CHECK (k_threshold >= 5 AND k_threshold <= 1000),
    small_cell_threshold  integer      NOT NULL CHECK (small_cell_threshold >= 1 AND small_cell_threshold <= 1000),
    max_rows              integer      CHECK (max_rows IS NULL OR max_rows >= 1),
    updated_by            varchar(120) NOT NULL,
    updated_at            timestamptz  NOT NULL,
    version               bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id)
);
SELECT platform.enable_tenant_rls('research_ctms.export_privacy_config');
GRANT SELECT, INSERT, UPDATE ON research_ctms.export_privacy_config TO opes_app;

CREATE TABLE research_ctms.category_export_job (
    tenant_id              varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                     varchar(64)  NOT NULL,
    export_category        varchar(48)  NOT NULL,
    domain                 varchar(40)  NOT NULL,
    format                 varchar(10)  NOT NULL CHECK (format IN ('json', 'csv')),
    irb_protocol           varchar(120) NOT NULL CHECK (btrim(irb_protocol) <> ''),
    intended_use           varchar(300) NOT NULL CHECK (btrim(intended_use) <> ''),
    facility_ids           jsonb        NOT NULL CHECK (jsonb_typeof(facility_ids) = 'array' AND jsonb_array_length(facility_ids) > 0),
    k_threshold            integer      NOT NULL CHECK (k_threshold >= 5),
    small_cell_threshold   integer      NOT NULL CHECK (small_cell_threshold >= 1),
    max_rows               integer      NOT NULL CHECK (max_rows >= 1),
    max_bytes              bigint       NOT NULL CHECK (max_bytes >= 1),
    requested_by           varchar(120) NOT NULL,
    requester_roles        jsonb        NOT NULL CHECK (jsonb_typeof(requester_roles) = 'array'),
    requested_at           timestamptz  NOT NULL,
    status                 varchar(10)  NOT NULL CHECK (status IN ('queued', 'running', 'succeeded', 'failed', 'expired', 'cancelled')),
    started_at             timestamptz,
    finished_at            timestamptz,
    expires_at             timestamptz,
    cancelled_by           varchar(120),
    error_code             varchar(40),
    error_message          varchar(500),
    salt_key_version       integer,
    record_count           bigint       CHECK (record_count IS NULL OR record_count >= 0),
    source_record_count    bigint       CHECK (source_record_count IS NULL OR source_record_count >= 0),
    removed_by_k_anonymity bigint       CHECK (removed_by_k_anonymity IS NULL OR removed_by_k_anonymity >= 0),
    filename               varchar(200),
    mime_type              varchar(80),
    checksum_sha256        char(64),
    byte_size              bigint,
    privacy_report         jsonb,
    payload                text,
    version                bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT category_export_job_failed_code CHECK ((status = 'failed') = (error_code IS NOT NULL)),
    CONSTRAINT category_export_job_succeeded_payload CHECK (status <> 'succeeded' OR (payload IS NOT NULL AND expires_at IS NOT NULL AND checksum_sha256 IS NOT NULL)),
    CONSTRAINT category_export_job_no_payload_unless_succeeded CHECK (status = 'succeeded' OR payload IS NULL),
    CONSTRAINT category_export_job_checksum CHECK (payload IS NULL OR checksum_sha256 = encode(sha256(convert_to(payload, 'UTF8')), 'hex')),
    CONSTRAINT category_export_job_bytes CHECK (payload IS NULL OR (byte_size = octet_length(convert_to(payload, 'UTF8')) AND byte_size <= max_bytes)),
    CONSTRAINT category_export_job_rows CHECK (record_count IS NULL OR record_count <= max_rows),
    CONSTRAINT category_export_job_cancelled_by CHECK ((status = 'cancelled') = (cancelled_by IS NOT NULL))
);
CREATE INDEX category_export_job_time_idx ON research_ctms.category_export_job (tenant_id, requested_at DESC, id DESC);
CREATE INDEX category_export_job_status_idx ON research_ctms.category_export_job (tenant_id, status, requested_at);

-- Legal moves only: queued -> running|cancelled|failed, running -> succeeded|failed|cancelled, succeeded -> expired. The request is immutable; an expired job keeps
-- its record but loses its payload. Jobs are never deleted.
CREATE FUNCTION research_ctms.category_export_job_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'export jobs cannot be deleted' USING ERRCODE = '42501';
    END IF;
    IF NOT ((OLD.status = 'queued' AND NEW.status IN ('running', 'cancelled', 'failed'))
         OR (OLD.status = 'running' AND NEW.status IN ('succeeded', 'failed', 'cancelled'))
         OR (OLD.status = 'succeeded' AND NEW.status = 'expired')) THEN
        RAISE EXCEPTION 'illegal export job transition % -> %', OLD.status, NEW.status USING ERRCODE = '23514';
    END IF;
    IF (NEW.tenant_id, NEW.id, NEW.export_category, NEW.domain, NEW.format, NEW.irb_protocol, NEW.intended_use, NEW.facility_ids, NEW.k_threshold, NEW.small_cell_threshold, NEW.max_rows, NEW.max_bytes,
        NEW.requested_by, NEW.requester_roles, NEW.requested_at)
       IS DISTINCT FROM (OLD.tenant_id, OLD.id, OLD.export_category, OLD.domain, OLD.format, OLD.irb_protocol, OLD.intended_use, OLD.facility_ids, OLD.k_threshold, OLD.small_cell_threshold, OLD.max_rows, OLD.max_bytes,
        OLD.requested_by, OLD.requester_roles, OLD.requested_at) THEN
        RAISE EXCEPTION 'the request of an export job is immutable' USING ERRCODE = '23514';
    END IF;
    IF NEW.status = 'expired' AND NEW.payload IS NOT NULL THEN
        RAISE EXCEPTION 'an expired export job keeps no payload' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER category_export_job_guard BEFORE UPDATE OR DELETE ON research_ctms.category_export_job FOR EACH ROW EXECUTE FUNCTION research_ctms.category_export_job_guard();

SELECT platform.enable_tenant_rls('research_ctms.category_export_job');
GRANT SELECT, INSERT, UPDATE ON research_ctms.category_export_job TO opes_app;   -- no DELETE
