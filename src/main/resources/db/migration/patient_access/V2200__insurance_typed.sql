-- Pass 3A-1b: typed insurance policies and verification log (expand step; JSON scaffold insurance_policies from V2000 untouched).
-- Source: TypeScript PatientInsurancePolicy / InsuranceVerificationLog (src/types/index.ts:248-268).

CREATE TABLE patient_access.insurance_policy (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id               varchar(120) NOT NULL,
    facility_id      varchar(64),                                   -- copied from the patient's facility
    patient_id       varchar(120) NOT NULL,
    provider         varchar(40)  NOT NULL CHECK (provider IN ('CNPS','AXA Mansard','Orange Assurance','MTN Save','Allianz','NSIA','Chanas')),
    policy_number    varchar(80)  NOT NULL CHECK (btrim(policy_number) <> ''),
    group_number     varchar(80),
    expiry_date      date         NOT NULL,
    coverage_level   varchar(20)  NOT NULL CHECK (coverage_level IN ('Standard','Premium','VIP')),
    status           varchar(30)  NOT NULL CHECK (status IN ('active','expired','suspended','pending_verification')),
    last_verified_at timestamptz,
    version          bigint       NOT NULL DEFAULT 1,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, patient_id) REFERENCES patient_access.patient (tenant_id, id)
);
-- A patient cannot hold the same provider policy twice (new integrity rule, D25).
CREATE UNIQUE INDEX insurance_policy_patient_uq ON patient_access.insurance_policy (tenant_id, patient_id, provider, policy_number);
CREATE INDEX insurance_policy_patient_idx ON patient_access.insurance_policy (tenant_id, patient_id);

CREATE TABLE patient_access.insurance_verification (
    tenant_id           varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                  varchar(120) NOT NULL,
    facility_id         varchar(64),
    policy_id           varchar(120) NOT NULL,
    verified_at         timestamptz  NOT NULL DEFAULT now(),
    status              varchar(10)  NOT NULL CHECK (status IN ('verified','denied','error')),
    message             varchar(500) NOT NULL,
    verified_by         varchar(120) NOT NULL,                      -- from the verified token, never client-supplied
    is_offline_override boolean      NOT NULL DEFAULT false,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, policy_id) REFERENCES patient_access.insurance_policy (tenant_id, id)
);
CREATE INDEX insurance_verification_policy_idx ON patient_access.insurance_verification (tenant_id, policy_id, verified_at DESC);

SELECT platform.enable_tenant_rls('patient_access.insurance_policy');
SELECT platform.enable_tenant_rls('patient_access.insurance_verification');
GRANT SELECT, INSERT, UPDATE ON patient_access.insurance_policy TO opes_app;
GRANT SELECT, INSERT ON patient_access.insurance_verification TO opes_app;     -- append-only log
