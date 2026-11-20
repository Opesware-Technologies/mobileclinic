-- Patient transmission-based / protective precautions shown on the mobile patient banner. The infection-control register's isolation log is a free-form
-- form (no typed fields), so it cannot be read reliably; this is the typed record. Types follow the standard transmission-based categories
-- (contact, droplet, airborne) plus protective isolation. Ended, never deleted. Flag api.mobile_practitioner (default OFF).
CREATE TABLE patient_access.patient_precaution (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    patient_id  varchar(120) NOT NULL,
    facility_id varchar(64),
    precaution  varchar(12)  NOT NULL CHECK (precaution IN ('contact', 'droplet', 'airborne', 'protective')),
    note        varchar(500),
    started_at  timestamptz  NOT NULL,
    started_by  varchar(120) NOT NULL,
    ended_at    timestamptz,
    ended_by    varchar(120),
    version     bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, patient_id) REFERENCES patient_access.patient (tenant_id, id),
    CONSTRAINT precaution_end_complete CHECK ((ended_at IS NULL) = (ended_by IS NULL)),
    CONSTRAINT precaution_end_after_start CHECK (ended_at IS NULL OR ended_at >= started_at)
);
CREATE UNIQUE INDEX patient_precaution_one_active ON patient_access.patient_precaution (tenant_id, patient_id, precaution) WHERE ended_at IS NULL;
CREATE INDEX patient_precaution_patient_idx ON patient_access.patient_precaution (tenant_id, patient_id, started_at DESC, id DESC);
SELECT platform.enable_tenant_rls('patient_access.patient_precaution');
GRANT SELECT, INSERT, UPDATE ON patient_access.patient_precaution TO opes_app;
