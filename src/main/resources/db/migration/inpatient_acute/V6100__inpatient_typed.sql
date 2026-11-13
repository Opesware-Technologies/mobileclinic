-- Pass 3B-2: typed wards, beds, admissions and nursing notes (expand step; JSON scaffold tables from V6000 untouched).
-- Source: TypeScript Ward/Bed/InpatientAdmission/NursingNote (types/index.ts:402-440), admitPatient/dischargePatient/markBedClean/addNursingNote (offlineSqlEngine.ts:3382-3490).

CREATE TABLE inpatient_acute.ward (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    facility_id varchar(64),
    name        varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    category    varchar(20)  NOT NULL CHECK (category IN ('general', 'pediatric', 'maternity', 'surgical', 'icu')),
    capacity    integer      NOT NULL CHECK (capacity >= 0),
    version     bigint       NOT NULL DEFAULT 1,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id)
);

CREATE TABLE inpatient_acute.bed (
    tenant_id             varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                    varchar(120) NOT NULL,
    facility_id           varchar(64),
    ward_id               varchar(120) NOT NULL,
    label                 varchar(60)  NOT NULL CHECK (btrim(label) <> ''),
    status                varchar(10)  NOT NULL CHECK (status IN ('available', 'occupied', 'reserved', 'cleaning')),
    current_admission_id  varchar(120),
    version               bigint       NOT NULL DEFAULT 1,
    created_at            timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, ward_id) REFERENCES inpatient_acute.ward (tenant_id, id),
    CONSTRAINT bed_occupied_consistent CHECK ((status = 'occupied') = (current_admission_id IS NOT NULL))
);
CREATE UNIQUE INDEX bed_label_uq ON inpatient_acute.bed (tenant_id, ward_id, label);

CREATE TABLE inpatient_acute.admission (
    tenant_id             varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                    varchar(120) NOT NULL,
    facility_id           varchar(64),
    patient_id            varchar(120) NOT NULL,
    patient_name          varchar(200) NOT NULL,
    ward_id               varchar(120) NOT NULL,
    bed_id                varchar(120) NOT NULL,
    admitted_at           timestamptz  NOT NULL,
    admitted_by           varchar(200) NOT NULL,
    admitted_by_actor     varchar(120) NOT NULL,
    provisional_diagnosis text         NOT NULL CHECK (btrim(provisional_diagnosis) <> ''),
    status                varchar(12)  NOT NULL CHECK (status IN ('admitted', 'discharged', 'transferred')),
    discharged_at         timestamptz,
    discharged_by_actor   varchar(120),
    summary               text,
    version               bigint       NOT NULL DEFAULT 1,
    created_at            timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, bed_id) REFERENCES inpatient_acute.bed (tenant_id, id),
    CONSTRAINT admission_discharge_consistent CHECK ((status = 'discharged') = (discharged_at IS NOT NULL))
);
-- a bed holds at most one active admission (TypeScript did not check, so a bed could be double-booked)
CREATE UNIQUE INDEX admission_active_bed_uq ON inpatient_acute.admission (tenant_id, bed_id) WHERE status = 'admitted';
CREATE INDEX admission_patient_idx ON inpatient_acute.admission (tenant_id, patient_id, admitted_at DESC);
CREATE INDEX admission_status_idx ON inpatient_acute.admission (tenant_id, status, admitted_at DESC);

CREATE TABLE inpatient_acute.nursing_note (
    tenant_id     varchar(64)  NOT NULL,
    id            varchar(120) NOT NULL,
    facility_id   varchar(64),
    admission_id  varchar(120) NOT NULL,
    nurse_name    varchar(200) NOT NULL,
    recorded_by_actor varchar(120) NOT NULL,
    vitals_json   jsonb,
    observation   text         NOT NULL CHECK (btrim(observation) <> ''),
    interventions text         NOT NULL DEFAULT '',
    noted_at      timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, admission_id) REFERENCES inpatient_acute.admission (tenant_id, id)
);
CREATE INDEX nursing_note_adm_idx ON inpatient_acute.nursing_note (tenant_id, admission_id, noted_at DESC);

SELECT platform.enable_tenant_rls('inpatient_acute.ward');
SELECT platform.enable_tenant_rls('inpatient_acute.bed');
SELECT platform.enable_tenant_rls('inpatient_acute.admission');
SELECT platform.enable_tenant_rls('inpatient_acute.nursing_note');
GRANT SELECT, INSERT, UPDATE ON inpatient_acute.ward TO opes_app;
GRANT SELECT, INSERT, UPDATE ON inpatient_acute.bed TO opes_app;
GRANT SELECT, INSERT, UPDATE ON inpatient_acute.admission TO opes_app;
GRANT SELECT, INSERT ON inpatient_acute.nursing_note TO opes_app;              -- clinical documentation is append-only
