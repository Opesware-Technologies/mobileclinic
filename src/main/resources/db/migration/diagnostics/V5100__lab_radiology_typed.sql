-- Pass 3B-1: typed laboratory orders + results and radiology studies (expand step; JSON scaffold tables from V5000 untouched).
-- Source: TypeScript LabOrderRequest/LabResultItem (types/index.ts:605-640), RadiologyStudy (473), createLabOrder/updateSpecimenStatus/recordLabResult/
-- cancelLabOrder (offlineSqlEngine.ts:3777-3915), orderRadiology/updateRadiologyStudy (3540-3566). No foreign keys into other modules.

CREATE TABLE diagnostics.sequence_counter (
    tenant_id   varchar(64) NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id varchar(64) NOT NULL DEFAULT '',
    name        varchar(30) NOT NULL,
    year        integer     NOT NULL,
    next_value  bigint      NOT NULL CHECK (next_value >= 0),
    PRIMARY KEY (tenant_id, facility_id, name, year)
);

CREATE TABLE diagnostics.lab_order (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    accession_number   varchar(40)  NOT NULL,
    patient_id         varchar(120) NOT NULL,
    patient_name       varchar(200) NOT NULL,
    clinic_number      varchar(40)  NOT NULL,
    test_category      varchar(20)  NOT NULL CHECK (test_category IN ('hematology', 'parasitology', 'biochemistry', 'microbiology', 'serology', 'urinalysis')),
    test_name          varchar(200) NOT NULL CHECK (btrim(test_name) <> ''),
    specimen_type      varchar(10)  NOT NULL CHECK (specimen_type IN ('blood', 'serum', 'urine', 'sputum', 'swab', 'stool', 'csf')),
    specimen_status    varchar(20)  NOT NULL CHECK (specimen_status IN ('pending_collection', 'collected', 'received', 'processing', 'completed', 'rejected')),
    urgency            varchar(20)  NOT NULL CHECK (urgency IN ('routine', 'urgent', 'stat_emergency')),
    clinical_indication text        NOT NULL DEFAULT '',
    requested_by       varchar(200) NOT NULL,                          -- display name as entered
    requested_by_actor varchar(120) NOT NULL,                          -- authenticated actor
    requested_at       timestamptz  NOT NULL,
    collected_at       timestamptz,
    received_at        timestamptz,
    completed_at       timestamptz,
    status             varchar(15)  NOT NULL CHECK (status IN ('pending', 'in_progress', 'completed', 'cancelled')),
    interpretation     text,
    performed_by       varchar(200),
    performed_by_actor varchar(120),
    verified_by_actor  varchar(120),                                   -- authenticated actor; TypeScript defaulted to a named demo doctor
    has_critical       boolean      NOT NULL DEFAULT false,
    cancel_reason      varchar(500),
    version            bigint       NOT NULL DEFAULT 1,
    created_at         timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT lab_completed_consistent CHECK ((status = 'completed') = (completed_at IS NOT NULL AND verified_by_actor IS NOT NULL)),
    CONSTRAINT lab_cancelled_consistent CHECK (status <> 'cancelled' OR specimen_status = 'rejected')
);
CREATE UNIQUE INDEX lab_accession_uq ON diagnostics.lab_order (tenant_id, COALESCE(facility_id, ''), accession_number);
CREATE INDEX lab_order_patient_idx ON diagnostics.lab_order (tenant_id, patient_id, requested_at DESC);
CREATE INDEX lab_order_status_idx ON diagnostics.lab_order (tenant_id, status, requested_at DESC);

CREATE TABLE diagnostics.lab_result (
    tenant_id       varchar(64)  NOT NULL,
    lab_order_id    varchar(120) NOT NULL,
    position        smallint     NOT NULL CHECK (position >= 0),
    facility_id     varchar(64),
    parameter       varchar(200) NOT NULL CHECK (btrim(parameter) <> ''),
    value           varchar(200) NOT NULL,
    unit            varchar(60)  NOT NULL,
    reference_range varchar(120) NOT NULL,
    flag            varchar(10)  CHECK (flag IN ('normal', 'high', 'low', 'critical')),
    PRIMARY KEY (tenant_id, lab_order_id, position),
    FOREIGN KEY (tenant_id, lab_order_id) REFERENCES diagnostics.lab_order (tenant_id, id)
);

CREATE TABLE diagnostics.lab_order_note (
    tenant_id    varchar(64)  NOT NULL,
    id           bigint GENERATED ALWAYS AS IDENTITY,
    lab_order_id varchar(120) NOT NULL,
    facility_id  varchar(64),
    note         varchar(1000) NOT NULL CHECK (btrim(note) <> ''),
    noted_by     varchar(120) NOT NULL,
    noted_at     timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, lab_order_id) REFERENCES diagnostics.lab_order (tenant_id, id)
);
CREATE INDEX lab_order_note_idx ON diagnostics.lab_order_note (tenant_id, lab_order_id, id);

CREATE TABLE diagnostics.radiology_study (
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id             varchar(120) NOT NULL,
    facility_id    varchar(64),
    study_number   varchar(40)  NOT NULL,
    patient_id     varchar(120) NOT NULL,
    patient_name   varchar(200) NOT NULL,
    study_type     varchar(12)  NOT NULL CHECK (study_type IN ('xray', 'ultrasound', 'ct', 'mri')),
    body_part      varchar(200) NOT NULL CHECK (btrim(body_part) <> ''),
    ordered_at     timestamptz  NOT NULL,
    ordered_by_actor varchar(120) NOT NULL,
    status         varchar(12)  NOT NULL CHECK (status IN ('ordered', 'performed', 'interpreted', 'completed', 'rejected')),
    findings       text,
    interpretation text,
    completed_by_actor varchar(120),
    completed_at   timestamptz,
    version        bigint       NOT NULL DEFAULT 1,
    created_at     timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT radiology_completed_consistent CHECK ((status = 'completed') = (completed_at IS NOT NULL AND completed_by_actor IS NOT NULL))
);
CREATE UNIQUE INDEX radiology_number_uq ON diagnostics.radiology_study (tenant_id, COALESCE(facility_id, ''), study_number);
CREATE INDEX radiology_patient_idx ON diagnostics.radiology_study (tenant_id, patient_id, ordered_at DESC);

SELECT platform.enable_tenant_rls('diagnostics.sequence_counter');
SELECT platform.enable_tenant_rls('diagnostics.lab_order');
SELECT platform.enable_tenant_rls('diagnostics.lab_result');
SELECT platform.enable_tenant_rls('diagnostics.lab_order_note');
SELECT platform.enable_tenant_rls('diagnostics.radiology_study');
GRANT SELECT, INSERT, UPDATE ON diagnostics.sequence_counter TO opes_app;
GRANT SELECT, INSERT, UPDATE ON diagnostics.lab_order TO opes_app;
GRANT SELECT, INSERT ON diagnostics.lab_result TO opes_app;                    -- results are written once (amendments are not supported yet)
GRANT SELECT, INSERT ON diagnostics.lab_order_note TO opes_app;                -- append-only
GRANT SELECT, INSERT, UPDATE ON diagnostics.radiology_study TO opes_app;
