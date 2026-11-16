-- Module 23 (BUILDING, G1): generic clinical records. The blueprint lists the forms but no fields: answers are a JSON object checked for shape only. No clinical rule, score or threshold is stored or computed.
-- Records are never deleted (SELECT, INSERT, UPDATE only); updates need the record version (If-Match).
CREATE TABLE specialties.maternity_form_record (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120) NOT NULL,
    linked_patient_id  varchar(120),
    kind               varchar(60)  NOT NULL CHECK (kind IN ('anc_card', 'birth_preparedness_plan', 'partograph', 'labour_delivery_record', 'caesarean_checklist', 'postnatal_care_mother', 'pmtct_pair_register', 'family_planning_log', 'cervical_screening', 'maternal_death_notification')),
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
CREATE INDEX maternity_form_record_page_idx ON specialties.maternity_form_record (tenant_id, recorded_at DESC, id DESC);
CREATE INDEX maternity_form_record_patient_idx ON specialties.maternity_form_record (tenant_id, patient_id, recorded_at DESC);
SELECT platform.enable_tenant_rls('specialties.maternity_form_record');
GRANT SELECT, INSERT, UPDATE ON specialties.maternity_form_record TO opes_app;
