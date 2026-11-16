-- Module 99 Adverse Drug Reaction Reports: reported -> assessed (WHO-UMC category chosen by the assessor) -> submitted to the regulator (reference) -> closed.
-- Basis (verification required, written from memory of the published text): WHO-UMC causality assessment system; ICH E2A (1994) seriousness criteria; ICH E2B(R3) individual case safety report
-- Rules are 'pending' in docs/CERTIFICATION_REGISTER.md. Causality is never computed: the assessor chooses the WHO-UMC category; the reporting deadline is not built in.
CREATE TABLE governance.vig_adr_report (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    facility_id  varchar(64)  NOT NULL,
    patient_id   varchar(120) NOT NULL,
    suspect_product varchar(200) NOT NULL CHECK (btrim(suspect_product) <> ''),
    reaction_description varchar(2000) NOT NULL CHECK (btrim(reaction_description) <> ''),
    onset_date date NOT NULL,
    serious boolean NOT NULL,
    seriousness_criterion varchar(40) NOT NULL CHECK (seriousness_criterion IN ('death', 'life_threatening', 'hospitalisation', 'disability', 'congenital_anomaly', 'other_medically_important')),
    causality varchar(40) CHECK (causality IN ('certain', 'probable', 'possible', 'unlikely', 'conditional', 'unassessable')),
    rationale varchar(2000),
    regulator_ref varchar(120),
    submitted_on date,
    outcome varchar(2000),
    causality_assessment_by varchar(120),
    causality_assessment_at timestamptz,
    regulator_submission_by varchar(120),
    regulator_submission_at timestamptz,
    closure_by varchar(120),
    closure_at timestamptz,
    status       varchar(30)  NOT NULL CHECK (status IN ('reported', 'assessed', 'submitted', 'closed')),
    created_by   varchar(120) NOT NULL,
    created_at   timestamptz  NOT NULL,
    updated_at   timestamptz  NOT NULL,
    version      bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX vig_adr_report_page_idx ON governance.vig_adr_report (tenant_id, facility_id, status, created_at DESC, id DESC);
CREATE INDEX vig_adr_report_patient_idx ON governance.vig_adr_report (tenant_id, patient_id, created_at DESC);
SELECT platform.enable_tenant_rls('governance.vig_adr_report');
GRANT SELECT, INSERT, UPDATE ON governance.vig_adr_report TO opes_app;      -- never deleted
