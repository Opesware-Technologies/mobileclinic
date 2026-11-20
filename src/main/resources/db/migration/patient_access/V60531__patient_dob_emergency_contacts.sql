-- Owner decision (mobile registration): date of birth (required on mobile registration; "approximate" when only an estimated year is known, common in
-- the field) and structured emergency contacts. date_of_birth may also be added by V60451 (mobile eMAR safety branch): IF NOT EXISTS keeps both orders safe.
ALTER TABLE patient_access.patient ADD COLUMN IF NOT EXISTS date_of_birth date;
ALTER TABLE patient_access.patient ADD COLUMN IF NOT EXISTS date_of_birth_approximate boolean NOT NULL DEFAULT false;

CREATE TABLE patient_access.patient_emergency_contact (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    patient_id   varchar(120) NOT NULL,
    facility_id  varchar(64),
    full_name    varchar(200) NOT NULL CHECK (btrim(full_name) <> ''),
    phone        varchar(30)  NOT NULL CHECK (btrim(phone) <> ''),
    relationship varchar(20)  NOT NULL CHECK (relationship IN ('parent', 'spouse_partner', 'child', 'sibling', 'other_relative', 'guardian', 'friend', 'other')),
    is_primary   boolean      NOT NULL DEFAULT false,
    created_at   timestamptz  NOT NULL,
    created_by   varchar(120) NOT NULL,
    removed_at   timestamptz,
    removed_by   varchar(120),
    version      bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, patient_id) REFERENCES patient_access.patient (tenant_id, id),
    CONSTRAINT emergency_contact_removed_complete CHECK ((removed_at IS NULL) = (removed_by IS NULL))
);
CREATE UNIQUE INDEX patient_emergency_contact_one_primary ON patient_access.patient_emergency_contact (tenant_id, patient_id) WHERE is_primary AND removed_at IS NULL;
CREATE INDEX patient_emergency_contact_patient_idx ON patient_access.patient_emergency_contact (tenant_id, patient_id, created_at, id);
SELECT platform.enable_tenant_rls('patient_access.patient_emergency_contact');
GRANT SELECT, INSERT, UPDATE ON patient_access.patient_emergency_contact TO opes_app;
