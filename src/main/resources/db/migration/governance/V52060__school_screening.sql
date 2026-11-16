-- Module 97 School Health Screening and Parent Notification: screened -> assessed -> parent notified (date and method) -> referred or closed.
-- Basis (verification required, written from memory of the published text): WHO and UNESCO Global standards for health-promoting schools (2021)
-- Rules are 'pending' in docs/CERTIFICATION_REGISTER.md. No screening threshold or referral criterion is built in: findings and the referral decision are typed by the school nurse or clinician.
CREATE TABLE governance.school_screening (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    facility_id  varchar(64)  NOT NULL,
    patient_id   varchar(120) NOT NULL,
    school_ref varchar(120) NOT NULL CHECK (btrim(school_ref) <> ''),
    screening_reason varchar(1000) NOT NULL CHECK (btrim(screening_reason) <> ''),
    findings varchar(4000),
    referral_needed boolean,
    notified_on date,
    notification_method varchar(40) CHECK (notification_method IN ('phone', 'letter', 'in_person', 'sms')),
    consent_ref varchar(120),
    referred_to varchar(200),
    outcome varchar(2000),
    assessment_by varchar(120),
    assessment_at timestamptz,
    parent_notification_by varchar(120),
    parent_notification_at timestamptz,
    referral_by varchar(120),
    referral_at timestamptz,
    closure_by varchar(120),
    closure_at timestamptz,
    status       varchar(30)  NOT NULL CHECK (status IN ('screened', 'assessed', 'notified', 'referred', 'closed')),
    created_by   varchar(120) NOT NULL,
    created_at   timestamptz  NOT NULL,
    updated_at   timestamptz  NOT NULL,
    version      bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX school_screening_page_idx ON governance.school_screening (tenant_id, facility_id, status, created_at DESC, id DESC);
CREATE INDEX school_screening_patient_idx ON governance.school_screening (tenant_id, patient_id, created_at DESC);
SELECT platform.enable_tenant_rls('governance.school_screening');
GRANT SELECT, INSERT, UPDATE ON governance.school_screening TO opes_app;      -- never deleted
