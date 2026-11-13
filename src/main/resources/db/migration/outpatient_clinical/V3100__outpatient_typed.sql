-- Pass 3A-2b: typed outpatient records (expand step; the JSON scaffold tables from V3000 are untouched).
-- Source: TypeScript PreconsultRecord, TriageVitalsRecord, ClinicalEncounter (+PrescribedItem, LabTestOrder), FollowUpRecord.
-- patient_id is a plain reference (NO foreign key into another module's schema); patient name / clinic number are snapshots taken at the visit.
-- Vital-sign columns carry only a non-negative sanity check: clinical ranges are rules (TriageScoring), never invented here.

CREATE TABLE outpatient_clinical.preconsult (
    tenant_id               varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                      varchar(120) NOT NULL,
    facility_id             varchar(64),
    patient_id              varchar(120) NOT NULL,
    patient_name            varchar(200) NOT NULL,
    clinic_number           varchar(40)  NOT NULL,
    reason_for_visit        varchar(500) NOT NULL CHECK (btrim(reason_for_visit) <> ''),
    symptom_notes           varchar(2000),
    duration_value          integer      NOT NULL CHECK (duration_value >= 0),
    duration_unit           varchar(10)  NOT NULL CHECK (duration_unit IN ('hours', 'days', 'weeks', 'months')),
    took_prior_medication   boolean      NOT NULL,
    prior_medication_details varchar(1000),
    pain_score              smallint     NOT NULL CHECK (pain_score BETWEEN 0 AND 10),
    triage_acuity           varchar(10)  NOT NULL CHECK (triage_acuity IN ('emergency', 'urgent', 'routine')),
    status                  varchar(10)  NOT NULL DEFAULT 'waiting' CHECK (status IN ('waiting', 'completed')),
    closed_by_encounter_id  varchar(120),
    created_by              varchar(120) NOT NULL,
    created_at              timestamptz  NOT NULL DEFAULT now(),
    version                 bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT preconsult_closed_consistent CHECK ((status = 'completed') = (closed_by_encounter_id IS NOT NULL))
);
CREATE INDEX preconsult_queue_idx ON outpatient_clinical.preconsult (tenant_id, status, created_at DESC);
CREATE INDEX preconsult_patient_idx ON outpatient_clinical.preconsult (tenant_id, patient_id);

CREATE TABLE outpatient_clinical.preconsult_symptom (
    tenant_id     varchar(64)  NOT NULL,
    preconsult_id varchar(120) NOT NULL,
    position      smallint     NOT NULL CHECK (position >= 0),
    facility_id   varchar(64),
    symptom       varchar(200) NOT NULL CHECK (btrim(symptom) <> ''),
    PRIMARY KEY (tenant_id, preconsult_id, position),
    FOREIGN KEY (tenant_id, preconsult_id) REFERENCES outpatient_clinical.preconsult (tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE outpatient_clinical.triage_vitals (
    tenant_id           varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                  varchar(120) NOT NULL,
    facility_id         varchar(64),
    preconsult_id       varchar(120) NOT NULL,
    patient_id          varchar(120) NOT NULL,
    systolic_bp         numeric(6, 1) CHECK (systolic_bp >= 0),
    diastolic_bp        numeric(6, 1) CHECK (diastolic_bp >= 0),
    heart_rate          numeric(6, 1) CHECK (heart_rate >= 0),
    respiratory_rate    numeric(6, 1) CHECK (respiratory_rate >= 0),
    temperature_c       numeric(5, 2) CHECK (temperature_c >= 0),
    spo2_percent        numeric(5, 1) CHECK (spo2_percent >= 0),
    blood_glucose_mg_dl numeric(7, 1) CHECK (blood_glucose_mg_dl >= 0),
    weight_kg           numeric(6, 2) CHECK (weight_kg >= 0),
    acuity              varchar(10)  NOT NULL CHECK (acuity IN ('emergency', 'urgent', 'routine')),
    recorded_by         varchar(120) NOT NULL,
    recorded_at         timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, preconsult_id) REFERENCES outpatient_clinical.preconsult (tenant_id, id)
);
CREATE INDEX triage_vitals_preconsult_idx ON outpatient_clinical.triage_vitals (tenant_id, preconsult_id, recorded_at DESC);

CREATE TABLE outpatient_clinical.encounter (
    tenant_id             varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                    varchar(120) NOT NULL,
    facility_id           varchar(64),
    patient_id            varchar(120) NOT NULL,
    patient_name          varchar(200) NOT NULL,
    clinic_number         varchar(40)  NOT NULL,
    preconsult_id         varchar(120),
    clinician_actor_id    varchar(120) NOT NULL,                   -- authenticated actor (token)
    clinician_name        varchar(200) NOT NULL,                   -- display name as entered; informational
    clinician_role        varchar(10)  NOT NULL CHECK (clinician_role IN ('doctor', 'nurse')),
    encounter_date        date         NOT NULL,
    chief_complaint       varchar(1000) NOT NULL CHECK (btrim(chief_complaint) <> ''),
    examination_notes     text         NOT NULL,
    primary_diagnosis     varchar(500) NOT NULL CHECK (btrim(primary_diagnosis) <> ''),
    secondary_diagnosis   varchar(500),
    systolic_bp           numeric(6, 1) CHECK (systolic_bp >= 0),
    diastolic_bp          numeric(6, 1) CHECK (diastolic_bp >= 0),
    heart_rate            numeric(6, 1) CHECK (heart_rate >= 0),
    respiratory_rate      numeric(6, 1) CHECK (respiratory_rate >= 0),
    temperature_c         numeric(5, 2) CHECK (temperature_c >= 0),
    spo2_percent          numeric(5, 1) CHECK (spo2_percent >= 0),
    blood_glucose_mg_dl   numeric(7, 1) CHECK (blood_glucose_mg_dl >= 0),
    weight_kg             numeric(6, 2) CHECK (weight_kg >= 0),
    follow_up_required    boolean      NOT NULL,
    follow_up_date        date,
    follow_up_reason      varchar(500),
    encounter_notes       text,
    created_at            timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT encounter_followup_date CHECK (NOT follow_up_required OR follow_up_date IS NOT NULL)
);
CREATE INDEX encounter_patient_idx ON outpatient_clinical.encounter (tenant_id, patient_id, encounter_date DESC);

CREATE TABLE outpatient_clinical.encounter_prescription (
    tenant_id          varchar(64)  NOT NULL,
    encounter_id       varchar(120) NOT NULL,
    position           smallint     NOT NULL CHECK (position >= 0),
    facility_id        varchar(64),
    medication_id      varchar(120) NOT NULL,
    medication_name    varchar(200) NOT NULL CHECK (btrim(medication_name) <> ''),
    dosage             varchar(200) NOT NULL,
    frequency          varchar(200) NOT NULL,
    duration_days      integer      NOT NULL CHECK (duration_days >= 0),
    quantity_dispensed integer      NOT NULL CHECK (quantity_dispensed >= 0),
    instructions       varchar(1000) NOT NULL,
    PRIMARY KEY (tenant_id, encounter_id, position),
    FOREIGN KEY (tenant_id, encounter_id) REFERENCES outpatient_clinical.encounter (tenant_id, id)
);

CREATE TABLE outpatient_clinical.encounter_lab_test (
    tenant_id    varchar(64)  NOT NULL,
    encounter_id varchar(120) NOT NULL,
    position     smallint     NOT NULL CHECK (position >= 0),
    facility_id  varchar(64),
    test_name    varchar(200) NOT NULL CHECK (btrim(test_name) <> ''),
    result       varchar(200) NOT NULL,
    conducted_at timestamptz  NOT NULL,
    notes        varchar(1000),
    PRIMARY KEY (tenant_id, encounter_id, position),
    FOREIGN KEY (tenant_id, encounter_id) REFERENCES outpatient_clinical.encounter (tenant_id, id)
);

CREATE TABLE outpatient_clinical.follow_up (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                varchar(120) NOT NULL,
    facility_id       varchar(64),
    patient_id        varchar(120) NOT NULL,
    patient_name      varchar(200) NOT NULL,
    patient_phone     varchar(40)  NOT NULL,
    encounter_id      varchar(120),                                -- null for bulk campaigns (TypeScript used a fake "enc-bulk-..." id)
    origin            varchar(10)  NOT NULL CHECK (origin IN ('encounter', 'bulk')),
    due_date          date         NOT NULL,
    reason            varchar(600) NOT NULL CHECK (btrim(reason) <> ''),
    assigned_staff    varchar(200) NOT NULL,
    status            varchar(20)  NOT NULL CHECK (status IN ('pending', 'contacted', 'resolved', 'requires_visit')),
    last_contacted_at timestamptz,
    created_at        timestamptz  NOT NULL DEFAULT now(),
    version           bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT follow_up_origin_encounter CHECK ((origin = 'encounter') = (encounter_id IS NOT NULL))
);
CREATE INDEX follow_up_status_idx ON outpatient_clinical.follow_up (tenant_id, status, due_date);
CREATE INDEX follow_up_patient_idx ON outpatient_clinical.follow_up (tenant_id, patient_id);

CREATE TABLE outpatient_clinical.follow_up_note (
    tenant_id    varchar(64)  NOT NULL,
    follow_up_id varchar(120) NOT NULL,
    id           bigint GENERATED ALWAYS AS IDENTITY,
    facility_id  varchar(64),
    note         varchar(1000) NOT NULL CHECK (btrim(note) <> ''),
    noted_by     varchar(120) NOT NULL,
    noted_at     timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, follow_up_id) REFERENCES outpatient_clinical.follow_up (tenant_id, id) ON DELETE CASCADE
);
CREATE INDEX follow_up_note_idx ON outpatient_clinical.follow_up_note (tenant_id, follow_up_id, id);

SELECT platform.enable_tenant_rls('outpatient_clinical.preconsult');
SELECT platform.enable_tenant_rls('outpatient_clinical.preconsult_symptom');
SELECT platform.enable_tenant_rls('outpatient_clinical.triage_vitals');
SELECT platform.enable_tenant_rls('outpatient_clinical.encounter');
SELECT platform.enable_tenant_rls('outpatient_clinical.encounter_prescription');
SELECT platform.enable_tenant_rls('outpatient_clinical.encounter_lab_test');
SELECT platform.enable_tenant_rls('outpatient_clinical.follow_up');
SELECT platform.enable_tenant_rls('outpatient_clinical.follow_up_note');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.preconsult TO opes_app;          -- status only changes when an encounter closes the visit
GRANT SELECT, INSERT ON outpatient_clinical.preconsult_symptom, outpatient_clinical.triage_vitals TO opes_app;
GRANT SELECT, INSERT ON outpatient_clinical.encounter, outpatient_clinical.encounter_prescription, outpatient_clinical.encounter_lab_test TO opes_app;   -- clinical record: immutable
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.follow_up TO opes_app;
GRANT SELECT, INSERT ON outpatient_clinical.follow_up_note TO opes_app;
