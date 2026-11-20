-- S-21 (mobile audit wave): wristband codes get an optional expiry (set at issue from opes.mobile.wristband-ttl-hours; NULL = codes issued before this
-- migration, which keep working until re-issued or revoked) and are revoked automatically when the patient is discharged (consumer of
-- inpatient_acute.admission.discharged; its offset is kept below). An expired code answers 404 exactly like an unknown one.
ALTER TABLE patient_access.patient_wristband ADD COLUMN expires_at timestamptz;
ALTER TABLE patient_access.patient_wristband ADD CONSTRAINT wristband_expiry_after_issue CHECK (expires_at IS NULL OR expires_at > issued_at);

CREATE TABLE patient_access.wristband_discharge_cursor (
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    after_at       timestamptz  NOT NULL,
    after_event_id varchar(64)  NOT NULL,
    updated_at     timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id)
);
SELECT platform.enable_tenant_rls('patient_access.wristband_discharge_cursor');
GRANT SELECT, INSERT, UPDATE ON patient_access.wristband_discharge_cursor TO opes_app;
