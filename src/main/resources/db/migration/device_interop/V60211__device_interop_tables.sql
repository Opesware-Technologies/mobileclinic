-- Device interoperability. Tables live in the existing module schemas (diagnostics: lab interface + imaging references; patient_engagement: remote monitoring)
-- so the per-schema grants, backups and RLS coverage checks apply unchanged. Every table: tenant_id first in the key and in every index, forced RLS.
-- Privacy: raw analyser messages are NOT stored (only their SHA-256); no image bytes and no patient names are stored anywhere here.

-- Lab analyser interface: HL7 v2.5.1 ORU^R01 and ASTM E1394 / CLSI LIS2-A2 ----------------------------------------------------------------------------------
CREATE TABLE diagnostics.lab_interface_message (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                varchar(120) NOT NULL,
    standard          varchar(12)  NOT NULL CHECK (standard IN ('hl7v2', 'astm')),
    control_id        varchar(120) NOT NULL CHECK (btrim(control_id) <> ''),
    sender            varchar(240),
    message_sha256    char(64)     NOT NULL,
    partner_binding_id varchar(120) NOT NULL,
    partner_id        bigint       NOT NULL,
    order_count       integer      NOT NULL CHECK (order_count BETWEEN 1 AND 2000),
    preliminary_count integer      NOT NULL CHECK (preliminary_count >= 0),
    parked_count      integer      NOT NULL CHECK (parked_count >= 0),
    received_by_actor varchar(120) NOT NULL,
    received_at       timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
-- idempotent per message id: one row per (partner, MSH-10 / ASTM H.3 message control id); a retransmission with the same id is a replay, different content is a conflict
CREATE UNIQUE INDEX lab_interface_message_control_uq ON diagnostics.lab_interface_message (tenant_id, partner_id, control_id);
CREATE INDEX lab_interface_message_page_idx ON diagnostics.lab_interface_message (tenant_id, received_at DESC, id DESC);
SELECT platform.enable_tenant_rls('diagnostics.lab_interface_message');
GRANT SELECT, INSERT ON diagnostics.lab_interface_message TO opes_app;

CREATE TABLE diagnostics.lab_interface_order_result (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    message_id         varchar(120) NOT NULL,
    facility_id        varchar(64),
    accession          varchar(120),
    accession_source   varchar(12),
    patient_refs       jsonb        NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(patient_refs) = 'array'),
    results            jsonb        NOT NULL CHECK (jsonb_typeof(results) = 'array' AND jsonb_array_length(results) BETWEEN 1 AND 2000),
    -- results never reach the lab order on ingest: 'preliminary' = matched, awaiting human release; 'released' = written to the lab order through diagnostics.LabService
    state              varchar(12)  NOT NULL CHECK (state IN ('preliminary', 'parked', 'released', 'rejected')),
    park_reason        varchar(40)  CHECK (park_reason IN ('NO_ACCESSION', 'NO_MATCHING_ORDER', 'AMBIGUOUS_ORDER', 'ORDER_CLOSED', 'NOT_FINAL', 'UNSUPPORTED_VALUE', 'PATIENT_MISMATCH', 'FACILITY_NOT_ALLOWED')),
    lab_order_id       varchar(120),
    resolved_by_actor  varchar(120),
    resolved_at        timestamptz,
    reject_reason      varchar(500),
    released_by_actor  varchar(120),
    released_at        timestamptz,
    received_at        timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK (state <> 'parked' OR park_reason IS NOT NULL),
    CHECK (state NOT IN ('preliminary', 'released') OR lab_order_id IS NOT NULL),
    CHECK (state <> 'released' OR (released_by_actor IS NOT NULL AND released_at IS NOT NULL))
);
CREATE INDEX lab_interface_order_result_state_idx ON diagnostics.lab_interface_order_result (tenant_id, state, received_at DESC, id DESC);
CREATE INDEX lab_interface_order_result_message_idx ON diagnostics.lab_interface_order_result (tenant_id, message_id);
CREATE INDEX lab_interface_order_result_accession_idx ON diagnostics.lab_interface_order_result (tenant_id, accession);
SELECT platform.enable_tenant_rls('diagnostics.lab_interface_order_result');
GRANT SELECT, INSERT, UPDATE ON diagnostics.lab_interface_order_result TO opes_app;

-- Imaging: DICOMweb (DICOM PS3.18) study references; FHIR R4 ImagingStudy is generated from them -----------------------------------------------------------
CREATE TABLE diagnostics.imaging_study_ref (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120) NOT NULL,
    radiology_study_id varchar(120),
    study_instance_uid varchar(64)  NOT NULL CHECK (study_instance_uid ~ '^(0|[1-9][0-9]*)(\.(0|[1-9][0-9]*))+$'),
    accession_number   varchar(120),
    modalities         varchar(120) NOT NULL CHECK (modalities ~ '^[A-Z0-9_ ]{1,16}(,[A-Z0-9_ ]{1,16})*$'),
    started_at         timestamptz,
    description        varchar(500),
    number_of_series   integer      CHECK (number_of_series BETWEEN 0 AND 100000),
    number_of_instances integer     CHECK (number_of_instances BETWEEN 0 AND 10000000),
    dicomweb_base_url  varchar(500) NOT NULL CHECK (dicomweb_base_url ~ '^https://[^/@?#]+(/[^?#]*)?$'),
    status             varchar(20)  NOT NULL CHECK (status IN ('registered', 'available', 'cancelled', 'entered-in-error')),
    recorded_by_actor  varchar(120) NOT NULL,
    recorded_at        timestamptz  NOT NULL,
    updated_by_actor   varchar(120) NOT NULL,
    updated_at         timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE UNIQUE INDEX imaging_study_ref_uid_uq ON diagnostics.imaging_study_ref (tenant_id, study_instance_uid);
CREATE INDEX imaging_study_ref_page_idx ON diagnostics.imaging_study_ref (tenant_id, recorded_at DESC, id DESC);
CREATE INDEX imaging_study_ref_patient_idx ON diagnostics.imaging_study_ref (tenant_id, patient_id, recorded_at DESC, id DESC);
SELECT platform.enable_tenant_rls('diagnostics.imaging_study_ref');
GRANT SELECT, INSERT, UPDATE ON diagnostics.imaging_study_ref TO opes_app;   -- references are never deleted; a wrong one is 'entered-in-error'

-- Remote patient monitoring: device registry + FHIR R4 vital-signs observations --------------------------------------------------------------------------
CREATE TABLE patient_engagement.rpm_device (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120) NOT NULL,
    device_identifier  varchar(120) NOT NULL CHECK (btrim(device_identifier) <> ''),
    device_type        varchar(40)  NOT NULL CHECK (device_type IN ('blood_pressure_monitor', 'pulse_oximeter', 'thermometer', 'scale', 'heart_rate_monitor', 'respiratory_monitor', 'multi_parameter')),
    manufacturer       varchar(120),
    model              varchar(120),
    status             varchar(12)  NOT NULL CHECK (status IN ('active', 'retired')),
    registered_by_actor varchar(120) NOT NULL,
    registered_at      timestamptz  NOT NULL,
    updated_by_actor   varchar(120) NOT NULL,
    updated_at         timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE UNIQUE INDEX rpm_device_identifier_uq ON patient_engagement.rpm_device (tenant_id, device_identifier);
CREATE INDEX rpm_device_page_idx ON patient_engagement.rpm_device (tenant_id, registered_at DESC, id DESC);
CREATE INDEX rpm_device_patient_idx ON patient_engagement.rpm_device (tenant_id, patient_id, registered_at DESC);
SELECT platform.enable_tenant_rls('patient_engagement.rpm_device');
GRANT SELECT, INSERT, UPDATE ON patient_engagement.rpm_device TO opes_app;

CREATE TABLE patient_engagement.rpm_observation (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    patient_id         varchar(120) NOT NULL,
    device_id          varchar(120) NOT NULL,
    source_system      varchar(240) NOT NULL DEFAULT '',
    source_value       varchar(240) NOT NULL,
    status             varchar(12)  NOT NULL CHECK (status IN ('preliminary', 'final', 'amended', 'corrected')),
    loinc_code         varchar(12)  NOT NULL CHECK (loinc_code IN ('8867-4', '9279-1', '8310-5', '59408-5', '2708-6', '29463-7', '85354-9')),
    value_num          numeric(18, 6) NOT NULL CHECK (value_num >= 0),
    value_num2         numeric(18, 6) CHECK (value_num2 >= 0),
    unit               varchar(20)  NOT NULL CHECK (unit IN ('/min', 'Cel', '[degF]', '%', 'kg', 'g', '[lb_av]', 'mm[Hg]')),
    effective_at       timestamptz  NOT NULL,
    received_at        timestamptz  NOT NULL,
    received_by_actor  varchar(120) NOT NULL,
    partner_binding_id varchar(120) NOT NULL,
    PRIMARY KEY (tenant_id, id),
    CHECK ((loinc_code = '85354-9') = (value_num2 IS NOT NULL))
);
CREATE UNIQUE INDEX rpm_observation_source_uq ON patient_engagement.rpm_observation (tenant_id, device_id, source_system, source_value);
CREATE INDEX rpm_observation_patient_idx ON patient_engagement.rpm_observation (tenant_id, patient_id, effective_at DESC, id DESC);
CREATE INDEX rpm_observation_patient_code_idx ON patient_engagement.rpm_observation (tenant_id, patient_id, loinc_code, effective_at DESC, id DESC);
SELECT platform.enable_tenant_rls('patient_engagement.rpm_observation');
-- DELETE is granted for the bounded-storage rolling window ONLY (the oldest observations beyond the per-patient cap are removed on insert; see RemoteMonitoringService).
GRANT SELECT, INSERT, DELETE ON patient_engagement.rpm_observation TO opes_app;

-- Partner authentication: binds a caller (JWT subject of a device/middleware service account) to an ACTIVE interop partner of module 86
-- (research_ctms.interop_partner_endpoint registry) for one channel and facility. Lab and vitals ingest require an active binding of the caller;
-- DICOMweb references are accepted only for hosts of partners bound to the 'dicomweb' channel (per-tenant allowed hosts; nothing is ever called).
CREATE TABLE diagnostics.device_interop_partner_binding (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    partner_id         bigint       NOT NULL,
    channel            varchar(12)  NOT NULL CHECK (channel IN ('lab_results', 'vitals', 'dicomweb')),
    actor_id           varchar(120),
    facility_id        varchar(64),
    active             boolean      NOT NULL DEFAULT true,
    created_by_actor   varchar(120) NOT NULL,
    created_at         timestamptz  NOT NULL,
    updated_by_actor   varchar(120) NOT NULL,
    updated_at         timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK ((channel = 'dicomweb') = (actor_id IS NULL)),
    CHECK (channel = 'dicomweb' OR facility_id IS NOT NULL)
);
CREATE UNIQUE INDEX device_interop_partner_binding_actor_uq ON diagnostics.device_interop_partner_binding (tenant_id, channel, actor_id) WHERE active AND actor_id IS NOT NULL;
CREATE INDEX device_interop_partner_binding_page_idx ON diagnostics.device_interop_partner_binding (tenant_id, created_at DESC, id DESC);
SELECT platform.enable_tenant_rls('diagnostics.device_interop_partner_binding');
GRANT SELECT, INSERT, UPDATE ON diagnostics.device_interop_partner_binding TO opes_app;
