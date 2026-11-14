-- Role and permission catalogue (checklist module 87, 'RBAC' tab of FacilityManagementHub). Ported from src/db/enterpriseFacilityData.ts
-- (INITIAL_RBAC_ROLES: 6 roles x 7 permissions) and src/middleware/auth.ts (ROLE_DEFAULT_PERMISSIONS). Tenant scoped, RLS read AND write.
-- Nothing here is ever hard deleted: role/permission changes and role assignments are append-only event tables (insert-only grants + triggers).

-- Control-plane catalogue of permission codes (no tenant data); readable only inside a tenant-bound transaction, never writable by the app role.
CREATE TABLE platform.permission_codes (
    permission_code varchar(60) PRIMARY KEY,
    label           varchar(200) NOT NULL,
    source          varchar(12)  NOT NULL CHECK (source IN ('rbac_matrix', 'auth_ts', 'legacy'))
);
INSERT INTO platform.permission_codes (permission_code, label, source) VALUES
    ('manage_tenants', 'Provision New Facility Tenant Nodes', 'rbac_matrix'),
    ('modify_tariffs', 'Update National Tariff & Accounting Rules', 'rbac_matrix'),
    ('manage_hr', 'Manage Staff Employee Lifecycle', 'rbac_matrix'),
    ('forensic_audit', 'View SHA-256 Forensic Audit Trail', 'rbac_matrix'),
    ('clinical_consult', 'Conduct Clinical Consultations', 'rbac_matrix'),
    ('dispense_pharmacy', 'Authorize & Dispense Pharmaceuticals', 'rbac_matrix'),
    ('CLINICAL_PHI_EXPORT', 'Access & Export Raw Identified Clinical PHI', 'rbac_matrix'),
    ('RESEARCH_DEID_EXPORT', 'De-identified research export (server)', 'auth_ts'),
    ('ROTATE_STUDY_SALT', 'Rotate the research study salt (server)', 'auth_ts'),
    ('FHIR_INGEST', 'FHIR ingest (server)', 'auth_ts'),
    ('legacy.role.saas_admin', 'Compatibility: passes a placeholder check for role saas_admin', 'legacy'),
    ('legacy.role.research_officer', 'Compatibility: passes a placeholder check for role research_officer', 'legacy'),
    ('legacy.role.admin', 'Compatibility: passes a placeholder check for role admin', 'legacy'),
    ('legacy.role.clinician', 'Compatibility: passes a placeholder check for role clinician', 'legacy'),
    ('legacy.role.patient', 'Compatibility: passes a placeholder check for role patient', 'legacy'),
    ('legacy.role.fhir_partner', 'Compatibility: passes a placeholder check for role fhir_partner', 'legacy');
GRANT SELECT ON platform.permission_codes TO opes_app;
ALTER TABLE platform.permission_codes ENABLE ROW LEVEL SECURITY;
ALTER TABLE platform.permission_codes FORCE ROW LEVEL SECURITY;
CREATE POLICY catalogue_read ON platform.permission_codes FOR SELECT TO opes_app USING (platform.current_tenant_id() IS NOT NULL);

CREATE TABLE platform.roles (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    role_key    varchar(40)  NOT NULL CHECK (role_key ~ '^[a-z][a-z0-9_]{1,38}$'),
    name        varchar(160) NOT NULL,
    badge       varchar(60)  NOT NULL,
    description text         NOT NULL,
    sort_order  int          NOT NULL,
    created_at  timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, role_key)
);

CREATE TABLE platform.role_permissions (
    tenant_id       varchar(64) NOT NULL,
    role_key        varchar(40) NOT NULL,
    permission_code varchar(60) NOT NULL REFERENCES platform.permission_codes (permission_code),
    allowed         boolean     NOT NULL,
    updated_at      timestamptz NOT NULL,
    updated_by      varchar(120) NOT NULL,
    PRIMARY KEY (tenant_id, role_key, permission_code),
    FOREIGN KEY (tenant_id, role_key) REFERENCES platform.roles (tenant_id, role_key)
);

-- Append-only history of every change to a role's permissions (the seed defaults are not events).
CREATE TABLE platform.role_permission_events (
    seq             bigint GENERATED ALWAYS AS IDENTITY,
    event_id        uuid         PRIMARY KEY,
    tenant_id       varchar(64)  NOT NULL,
    role_key        varchar(40)  NOT NULL,
    permission_code varchar(60)  NOT NULL REFERENCES platform.permission_codes (permission_code),
    allowed         boolean      NOT NULL,
    actor_id        varchar(120) NOT NULL,
    reason          varchar(500),
    occurred_at     timestamptz  NOT NULL,
    FOREIGN KEY (tenant_id, role_key) REFERENCES platform.roles (tenant_id, role_key)
);
CREATE INDEX role_permission_events_idx ON platform.role_permission_events (tenant_id, role_key, seq);

-- Append-only role assignments: current state = the latest event per (subject, role); a revoke is a new row, never a delete.
CREATE TABLE platform.role_assignment_events (
    seq         bigint GENERATED ALWAYS AS IDENTITY,
    event_id    uuid         PRIMARY KEY,
    tenant_id   varchar(64)  NOT NULL,
    subject_id  varchar(120) NOT NULL CHECK (length(btrim(subject_id)) > 0),
    role_key    varchar(40)  NOT NULL,
    action      varchar(6)   NOT NULL CHECK (action IN ('grant', 'revoke')),
    actor_id    varchar(120) NOT NULL,
    reason      varchar(500),
    occurred_at timestamptz  NOT NULL,
    FOREIGN KEY (tenant_id, role_key) REFERENCES platform.roles (tenant_id, role_key)
);
CREATE INDEX role_assignment_events_subject_idx ON platform.role_assignment_events (tenant_id, subject_id, role_key, seq);

CREATE FUNCTION platform.role_events_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'role history is append-only (% on %)', TG_OP, TG_TABLE_NAME;
END
$$;
CREATE TRIGGER role_permission_events_immutable BEFORE UPDATE OR DELETE ON platform.role_permission_events FOR EACH ROW EXECUTE FUNCTION platform.role_events_immutable();
CREATE TRIGGER role_assignment_events_immutable BEFORE UPDATE OR DELETE ON platform.role_assignment_events FOR EACH ROW EXECUTE FUNCTION platform.role_events_immutable();

SELECT platform.enable_tenant_rls('platform.roles');
SELECT platform.enable_tenant_rls('platform.role_permissions');
SELECT platform.enable_tenant_rls('platform.role_permission_events');
SELECT platform.enable_tenant_rls('platform.role_assignment_events');

GRANT SELECT, INSERT ON platform.roles TO opes_app;
GRANT SELECT, INSERT, UPDATE (allowed, updated_at, updated_by) ON platform.role_permissions TO opes_app;
GRANT SELECT, INSERT ON platform.role_permission_events TO opes_app;
GRANT SELECT, INSERT ON platform.role_assignment_events TO opes_app;
