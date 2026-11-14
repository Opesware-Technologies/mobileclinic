-- De-identified export jobs and payload artefact records (D135-D139). A job is a state machine that can only move forward; a payload artefact is insert-only
-- and carries the checksum and the record-count attestation. NOTHING here transmits or releases data: there is no release column, no recipient and no download path.

CREATE TABLE research_ctms.export_job (
    tenant_id              varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                     varchar(64)  NOT NULL,
    pipeline_id            varchar(120) NOT NULL,
    pipeline_version       bigint       NOT NULL,           -- the pipeline is editable: the version used is part of the record
    irb_protocol           varchar(120) NOT NULL CHECK (btrim(irb_protocol) <> ''),
    intended_use           varchar(300) NOT NULL CHECK (btrim(intended_use) <> ''),
    k_threshold            integer      NOT NULL CHECK (k_threshold >= 5),
    requested_facility_ids jsonb        NOT NULL CHECK (jsonb_typeof(requested_facility_ids) = 'array' AND jsonb_array_length(requested_facility_ids) > 0),
    included_facility_ids  jsonb        NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(included_facility_ids) = 'array'),
    excluded_facility_ids  jsonb        NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(excluded_facility_ids) = 'array'),
    cross_facility         boolean      NOT NULL,
    requested_by_actor     varchar(120) NOT NULL,
    requested_at           timestamptz  NOT NULL,
    status                 varchar(10)  NOT NULL CHECK (status IN ('queued', 'running', 'completed', 'failed')),
    started_at             timestamptz,
    finished_at            timestamptz,
    error_code             varchar(40),
    error_message          varchar(500),
    version                bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, pipeline_id) REFERENCES research_ctms.deid_pipeline (tenant_id, id),
    CONSTRAINT export_job_failed_has_code CHECK ((status = 'failed') = (error_code IS NOT NULL)),
    CONSTRAINT export_job_terminal_has_finish CHECK ((status IN ('completed', 'failed')) = (finished_at IS NOT NULL)),
    CONSTRAINT export_job_started CHECK (status = 'queued' OR started_at IS NOT NULL)
);
CREATE INDEX export_job_time_idx ON research_ctms.export_job (tenant_id, requested_at DESC, id DESC);

-- A job moves queued -> running -> completed|failed and nothing else about it ever changes (the request, the requester and the facility sets are fixed once running).
CREATE FUNCTION research_ctms.export_job_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'export jobs cannot be deleted' USING ERRCODE = '42501';
    END IF;
    IF NOT ((OLD.status = 'queued' AND NEW.status = 'running') OR (OLD.status = 'running' AND NEW.status IN ('completed', 'failed'))) THEN
        RAISE EXCEPTION 'illegal export job transition % -> %', OLD.status, NEW.status USING ERRCODE = '23514';
    END IF;
    IF (NEW.tenant_id, NEW.id, NEW.pipeline_id, NEW.pipeline_version, NEW.irb_protocol, NEW.intended_use, NEW.k_threshold, NEW.requested_facility_ids, NEW.cross_facility, NEW.requested_by_actor, NEW.requested_at)
       IS DISTINCT FROM (OLD.tenant_id, OLD.id, OLD.pipeline_id, OLD.pipeline_version, OLD.irb_protocol, OLD.intended_use, OLD.k_threshold, OLD.requested_facility_ids, OLD.cross_facility, OLD.requested_by_actor, OLD.requested_at) THEN
        RAISE EXCEPTION 'the request of an export job is immutable' USING ERRCODE = '23514';
    END IF;
    IF OLD.status = 'running' AND (NEW.included_facility_ids IS DISTINCT FROM OLD.included_facility_ids OR NEW.excluded_facility_ids IS DISTINCT FROM OLD.excluded_facility_ids OR NEW.started_at IS DISTINCT FROM OLD.started_at) THEN
        RAISE EXCEPTION 'the facility sets of a running export job are immutable' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER export_job_guard BEFORE UPDATE OR DELETE ON research_ctms.export_job FOR EACH ROW EXECUTE FUNCTION research_ctms.export_job_guard();

SELECT platform.enable_tenant_rls('research_ctms.export_job');
GRANT SELECT, INSERT, UPDATE ON research_ctms.export_job TO opes_app;      -- no DELETE

-- Payload artefact: the de-identified payload as produced, its checksum and the attested counts. Insert-only. The database re-verifies the checksum and the record count.
CREATE TABLE research_ctms.export_payload (
    tenant_id             varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    job_id                varchar(64)  NOT NULL,
    filename              varchar(200) NOT NULL,
    mime_type             varchar(80)  NOT NULL,
    record_count          bigint       NOT NULL CHECK (record_count > 0),
    source_record_count   bigint       NOT NULL,
    removed_by_k_anonymity bigint      NOT NULL CHECK (removed_by_k_anonymity >= 0),
    records_by_facility   jsonb        NOT NULL CHECK (jsonb_typeof(records_by_facility) = 'object'),
    checksum_sha256       char(64)     NOT NULL,
    byte_size             bigint       NOT NULL,
    payload               text         NOT NULL,
    zero_phi_attested     boolean      NOT NULL,
    residual_phi_hits     bigint       NOT NULL CHECK (residual_phi_hits >= 0),
    certificate_id        varchar(40)  NOT NULL,
    certificate_status    varchar(20)  NOT NULL CHECK (certificate_status IN ('COMPLIANT_ZERO_PHI', 'NOT_ATTESTED')),
    scrubbing_log_id      varchar(40)  NOT NULL,
    created_at            timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, job_id),
    FOREIGN KEY (tenant_id, job_id) REFERENCES research_ctms.export_job (tenant_id, id),
    FOREIGN KEY (tenant_id, scrubbing_log_id) REFERENCES research_ctms.scrubbing_log (tenant_id, log_id),
    CONSTRAINT export_payload_counts CHECK (source_record_count >= record_count),
    CONSTRAINT export_payload_zero_phi CHECK (NOT zero_phi_attested OR residual_phi_hits = 0),
    CONSTRAINT export_payload_status CHECK ((certificate_status = 'COMPLIANT_ZERO_PHI') = zero_phi_attested),
    CONSTRAINT export_payload_checksum CHECK (checksum_sha256 = encode(sha256(convert_to(payload, 'UTF8')), 'hex')),
    CONSTRAINT export_payload_bytes CHECK (byte_size = octet_length(convert_to(payload, 'UTF8'))),
    CONSTRAINT export_payload_record_count CHECK (record_count = jsonb_array_length((payload::jsonb) -> 'records'))
);

CREATE FUNCTION research_ctms.export_payload_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'export payload records are append-only' USING ERRCODE = '42501';
END $$;
CREATE TRIGGER export_payload_guard BEFORE UPDATE OR DELETE ON research_ctms.export_payload FOR EACH ROW EXECUTE FUNCTION research_ctms.export_payload_guard();

SELECT platform.enable_tenant_rls('research_ctms.export_payload');
GRANT SELECT, INSERT ON research_ctms.export_payload TO opes_app;
