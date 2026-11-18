-- Module 56 Budgeting, treasury and fixed assets (D5560). Greenfield typed assessments computed server side from PUBLISHED standards (see BudgetingTreasuryAssetsInstruments; each rule is listed 'pending' in docs/CERTIFICATION_REGISTER.md).
-- The score, band and flags are stored with the rule edition that produced them, so a later rule update never rewrites history. Nothing here defines a clinic threshold or a price.
CREATE TABLE revenue_cycle.budgeting_treasury_assets_assessment (
    tenant_id     varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120)  NOT NULL,
    facility_id   varchar(64)   NOT NULL,
    patient_id    varchar(120),
    instrument    varchar(80)   NOT NULL CHECK (instrument ~ '^[a-z][a-z0-9_]{0,79}$'),
    inputs        jsonb         NOT NULL,
    score         numeric(12,3),
    band          varchar(80)   NOT NULL,
    flags         jsonb         NOT NULL DEFAULT '[]'::jsonb,
    details       jsonb         NOT NULL DEFAULT '{}'::jsonb,
    rule_edition  varchar(160)  NOT NULL,
    status        varchar(12)   NOT NULL CHECK (status IN ('recorded', 'reviewed')),
    recorded_by   varchar(120)  NOT NULL,
    recorded_at   timestamptz   NOT NULL,
    reviewed_by   varchar(120),
    reviewed_at   timestamptz,
    review_note   varchar(2000),
    updated_at    timestamptz   NOT NULL,
    version       bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK ((status = 'reviewed') = (reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL))
);
CREATE INDEX budgeting_treasury_assets_assessment_page_idx ON revenue_cycle.budgeting_treasury_assets_assessment (tenant_id, facility_id, recorded_at DESC, id DESC);
CREATE INDEX budgeting_treasury_assets_assessment_patient_idx ON revenue_cycle.budgeting_treasury_assets_assessment (tenant_id, patient_id, recorded_at DESC) WHERE patient_id IS NOT NULL;

SELECT platform.enable_tenant_rls('revenue_cycle.budgeting_treasury_assets_assessment');
GRANT SELECT, INSERT, UPDATE ON revenue_cycle.budgeting_treasury_assets_assessment TO opes_app;      -- reviewed, never deleted
