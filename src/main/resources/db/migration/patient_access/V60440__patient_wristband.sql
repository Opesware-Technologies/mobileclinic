-- Mobile practitioner app: QR wristband codes (opaque random tokens, never PHI). One ACTIVE code per patient; issuing a new one revokes the previous.
-- The code resolves to the patient banner through GET /api/v1/patient-access/wristbands/{code}. Flag api.mobile_practitioner (default OFF).
CREATE TABLE patient_access.patient_wristband (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    code        varchar(40)  NOT NULL CHECK (code ~ '^WB-[A-Z2-7]{26}$'),
    patient_id  varchar(120) NOT NULL,
    facility_id varchar(64),
    issued_by   varchar(120) NOT NULL,
    issued_at   timestamptz  NOT NULL,
    revoked_at  timestamptz,
    revoked_by  varchar(120),
    PRIMARY KEY (tenant_id, code),
    FOREIGN KEY (tenant_id, patient_id) REFERENCES patient_access.patient (tenant_id, id),
    CONSTRAINT wristband_revoke_complete CHECK ((revoked_at IS NULL) = (revoked_by IS NULL))
);
CREATE UNIQUE INDEX patient_wristband_one_active ON patient_access.patient_wristband (tenant_id, patient_id) WHERE revoked_at IS NULL;
CREATE INDEX patient_wristband_patient_idx ON patient_access.patient_wristband (tenant_id, patient_id, issued_at DESC);
SELECT platform.enable_tenant_rls('patient_access.patient_wristband');
GRANT SELECT, INSERT, UPDATE ON patient_access.patient_wristband TO opes_app;
