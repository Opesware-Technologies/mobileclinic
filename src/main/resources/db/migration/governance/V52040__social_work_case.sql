-- Module 80 Social Work Case Flow: referral -> assessed -> planned (typed review date) -> closed with an outcome.
-- Basis (verification required, written from memory of the published text): NASW Standards for Social Work Practice in Health Care Settings (2016)
-- Rules are 'pending' in docs/CERTIFICATION_REGISTER.md. No review interval, risk score or eligibility rule is built in: everything is typed by the social worker.
CREATE TABLE governance.social_work_case (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    facility_id  varchar(64)  NOT NULL,
    patient_id   varchar(120) NOT NULL,
    referral_reason varchar(2000) NOT NULL CHECK (btrim(referral_reason) <> ''),
    urgency varchar(40) NOT NULL CHECK (urgency IN ('routine', 'urgent')),
    assessment_summary varchar(4000),
    needs varchar(2000),
    goals varchar(4000),
    plan_review_date date,
    outcome varchar(2000),
    assessment_by varchar(120),
    assessment_at timestamptz,
    plan_by varchar(120),
    plan_at timestamptz,
    closure_by varchar(120),
    closure_at timestamptz,
    status       varchar(30)  NOT NULL CHECK (status IN ('referred', 'assessed', 'planned', 'closed')),
    created_by   varchar(120) NOT NULL,
    created_at   timestamptz  NOT NULL,
    updated_at   timestamptz  NOT NULL,
    version      bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX social_work_case_page_idx ON governance.social_work_case (tenant_id, facility_id, status, created_at DESC, id DESC);
CREATE INDEX social_work_case_patient_idx ON governance.social_work_case (tenant_id, patient_id, created_at DESC);
CREATE INDEX social_work_case_plan_review_date_idx ON governance.social_work_case (tenant_id, plan_review_date) WHERE status IN ('planned');
SELECT platform.enable_tenant_rls('governance.social_work_case');
GRANT SELECT, INSERT, UPDATE ON governance.social_work_case TO opes_app;      -- never deleted
