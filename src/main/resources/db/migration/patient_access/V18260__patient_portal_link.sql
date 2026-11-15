-- D421 (Pass 10B): patient <-> portal account link. The TypeScript PatientPortal looked ANY patient up by name/phone/clinic number (known defect WF-17);
-- the safe version gives a patient token access ONLY to the patients an administrator linked to that account (the token subject).
-- Links are never deleted: revoking sets status and revoked_at (UPDATE allowed, DELETE not granted). One active link per (account, patient).
CREATE TABLE patient_access.patient_portal_link (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    patient_id   varchar(120) NOT NULL,
    account_id   varchar(200) NOT NULL CHECK (btrim(account_id) <> ''),
    status       varchar(10)  NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'revoked')),
    linked_by    varchar(120) NOT NULL,
    linked_at    timestamptz  NOT NULL,
    revoked_by   varchar(120),
    revoked_at   timestamptz,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, patient_id) REFERENCES patient_access.patient (tenant_id, id),
    CONSTRAINT portal_link_revoke_consistent CHECK ((status = 'revoked') = (revoked_at IS NOT NULL))
);
CREATE UNIQUE INDEX portal_link_active_uq ON patient_access.patient_portal_link (tenant_id, account_id, patient_id) WHERE status = 'active';
CREATE INDEX portal_link_account_idx ON patient_access.patient_portal_link (tenant_id, account_id) WHERE status = 'active';
CREATE INDEX portal_link_patient_idx ON patient_access.patient_portal_link (tenant_id, patient_id, linked_at DESC);
SELECT platform.enable_tenant_rls('patient_access.patient_portal_link');
GRANT SELECT, INSERT, UPDATE ON patient_access.patient_portal_link TO opes_app;
