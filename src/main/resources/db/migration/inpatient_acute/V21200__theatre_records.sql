-- Pass 11a (D516): Operating Theatre, Anaesthesia & Surgery records (module 22) - blueprint 2.7 and section 13.5.
-- Generic records: the blueprint lists form names but no fields, so answers are a JSON object checked for shape only. No clinical values are seeded.

CREATE TABLE inpatient_acute.theatre_form_record (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120) NOT NULL,
    linked_patient_id  varchar(120) CHECK (linked_patient_id IS NULL),
    kind               varchar(60)  NOT NULL CHECK (kind IN ('preop_anaesthesia_airway_assessment', 'preop_nursing_checklist', 'surgical_site_marking', 'who_surgical_safety_checklist', 'intraop_anaesthesia_chart', 'intraop_nursing_count_sheet', 'operative_procedure_report', 'implant_prosthesis_log', 'pacu_aldrete_recovery', 'day_surgery_discharge')),
    reference          varchar(120),
    status             varchar(40) CHECK (status IS NULL),
    outcome            varchar(40) CHECK (outcome IS NULL),
    outcome_at         timestamptz,
    answers            jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(answers) = 'object'),
    notes              varchar(4000),
    recorded_by_actor  varchar(120) NOT NULL,
    recorded_at        timestamptz  NOT NULL,
    updated_by_actor   varchar(120) NOT NULL,
    updated_at         timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX theatre_form_record_page_idx ON inpatient_acute.theatre_form_record (tenant_id, recorded_at DESC, id DESC);
CREATE INDEX theatre_form_record_patient_idx ON inpatient_acute.theatre_form_record (tenant_id, patient_id, recorded_at DESC);
SELECT platform.enable_tenant_rls('inpatient_acute.theatre_form_record');
GRANT SELECT, INSERT, UPDATE ON inpatient_acute.theatre_form_record TO opes_app;   -- clinical records are never deleted

CREATE TABLE inpatient_acute.theatre_case (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120) NOT NULL,
    linked_patient_id  varchar(120) CHECK (linked_patient_id IS NULL),
    kind               varchar(60)  NOT NULL CHECK (kind IN ('theatre_case')),
    reference          varchar(120),
    status             varchar(40) NOT NULL CHECK (status IN ('booked', 'pre_op', 'safety_checklist', 'operation', 'pacu', 'transferred')),
    outcome            varchar(40) CHECK (outcome IS NULL OR outcome IN ('ward', 'home')),
    outcome_at         timestamptz,
    answers            jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(answers) = 'object'),
    notes              varchar(4000),
    recorded_by_actor  varchar(120) NOT NULL,
    recorded_at        timestamptz  NOT NULL,
    updated_by_actor   varchar(120) NOT NULL,
    updated_at         timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX theatre_case_page_idx ON inpatient_acute.theatre_case (tenant_id, recorded_at DESC, id DESC);
CREATE INDEX theatre_case_patient_idx ON inpatient_acute.theatre_case (tenant_id, patient_id, recorded_at DESC);
SELECT platform.enable_tenant_rls('inpatient_acute.theatre_case');
GRANT SELECT, INSERT, UPDATE ON inpatient_acute.theatre_case TO opes_app;   -- clinical records are never deleted

