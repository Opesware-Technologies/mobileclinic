-- Module 96 Long-Term Care Resident Plan: admitted -> care_planned (typed next review date) -> reviewed repeatedly -> discharged.
-- Basis (verification required, written from memory of the published text): US 42 CFR 483.20 (resident assessment and comprehensive care plan, reviewed periodically) and WHO Integrated care for older people (ICOPE) 2019
-- Rules are 'pending' in docs/CERTIFICATION_REGISTER.md. No review interval is built in: each review date is typed by the care team.
CREATE TABLE governance.ltc_resident_plan (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    facility_id  varchar(64)  NOT NULL,
    patient_id   varchar(120) NOT NULL,
    admission_summary varchar(2000) NOT NULL CHECK (btrim(admission_summary) <> ''),
    care_plan varchar(4000),
    next_review_date date,
    review_note varchar(4000),
    discharge_note varchar(2000),
    care_plan_by varchar(120),
    care_plan_at timestamptz,
    review_by varchar(120),
    review_at timestamptz,
    discharge_by varchar(120),
    discharge_at timestamptz,
    status       varchar(30)  NOT NULL CHECK (status IN ('admitted', 'care_planned', 'discharged')),
    created_by   varchar(120) NOT NULL,
    created_at   timestamptz  NOT NULL,
    updated_at   timestamptz  NOT NULL,
    version      bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX ltc_resident_plan_page_idx ON governance.ltc_resident_plan (tenant_id, facility_id, status, created_at DESC, id DESC);
CREATE INDEX ltc_resident_plan_patient_idx ON governance.ltc_resident_plan (tenant_id, patient_id, created_at DESC);
CREATE INDEX ltc_resident_plan_next_review_date_idx ON governance.ltc_resident_plan (tenant_id, next_review_date) WHERE status IN ('care_planned');
SELECT platform.enable_tenant_rls('governance.ltc_resident_plan');
GRANT SELECT, INSERT, UPDATE ON governance.ltc_resident_plan TO opes_app;      -- never deleted
