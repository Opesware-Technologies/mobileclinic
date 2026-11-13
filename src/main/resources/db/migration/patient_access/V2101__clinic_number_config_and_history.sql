-- Pass 3A-1a follow-up: admin-editable clinic number prefix (default MC) and an audit history of manual number edits.

CREATE TABLE patient_access.numbering_config (
    tenant_id   varchar(64) NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id varchar(64) NOT NULL DEFAULT '',               -- '' = tenant default
    prefix      varchar(10) NOT NULL DEFAULT 'MC' CHECK (prefix ~ '^[A-Z0-9]{1,10}$'),
    start_value bigint      NOT NULL DEFAULT 85 CHECK (start_value >= 0),
    updated_by  varchar(120),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, facility_id)
);

CREATE TABLE patient_access.clinic_number_history (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          bigint GENERATED ALWAYS AS IDENTITY,
    patient_id  varchar(120) NOT NULL,
    facility_id varchar(64),
    old_number  varchar(40)  NOT NULL,
    new_number  varchar(40)  NOT NULL,
    reason      varchar(500) NOT NULL CHECK (btrim(reason) <> ''),
    changed_by  varchar(120) NOT NULL,
    changed_at  timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, patient_id) REFERENCES patient_access.patient (tenant_id, id)
);
CREATE INDEX clinic_number_history_patient_idx ON patient_access.clinic_number_history (tenant_id, patient_id);

SELECT platform.enable_tenant_rls('patient_access.numbering_config');
SELECT platform.enable_tenant_rls('patient_access.clinic_number_history');
GRANT SELECT, INSERT, UPDATE ON patient_access.numbering_config TO opes_app;
GRANT SELECT, INSERT ON patient_access.clinic_number_history TO opes_app;   -- append-only: no UPDATE/DELETE
