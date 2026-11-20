-- S-11 (mobile audit wave): a portal link says WHO the account is to the patient (self | guardian | caregiver), WHAT it may see (scopes; NULL = every
-- portal area, the behaviour of links created before this migration, all of which are 'self') and UNTIL WHEN (valid_until; NULL = no end).
-- A guardian link on a minor is created with valid_until at the age of majority (per-tenant policy below). An adult patient holding a self link can
-- revoke the guardian/caregiver links on their own record (revoked_reason records who ended it: 'admin' or 'patient').
ALTER TABLE patient_access.patient_portal_link
    ADD COLUMN relationship   varchar(12)  NOT NULL DEFAULT 'self' CHECK (relationship IN ('self', 'guardian', 'caregiver')),
    ADD COLUMN scopes         varchar(300) CHECK (scopes IS NULL OR scopes ~ '^[a-z_]+(,[a-z_]+)*$'),
    ADD COLUMN valid_until    timestamptz,
    ADD COLUMN revoked_reason varchar(20)  CHECK (revoked_reason IS NULL OR revoked_reason IN ('admin', 'patient'));
ALTER TABLE patient_access.patient_portal_link ADD CONSTRAINT portal_link_valid_after_link CHECK (valid_until IS NULL OR valid_until > linked_at);

-- Per-tenant portal policy. age_of_majority: legal age at which a guardian link on a minor lapses. No row = the application default
-- (opes.portal.age-of-majority, 21: VERIFICATION REQUIRED against the tenant's jurisdiction before production use).
CREATE TABLE patient_access.portal_policy (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    age_of_majority smallint     NOT NULL CHECK (age_of_majority BETWEEN 14 AND 25),
    changed_by      varchar(120) NOT NULL,
    changed_at      timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id)
);
SELECT platform.enable_tenant_rls('patient_access.portal_policy');
GRANT SELECT, INSERT, UPDATE ON patient_access.portal_policy TO opes_app;
