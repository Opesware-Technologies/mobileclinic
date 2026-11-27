-- feat/rbac-tightening: generic break-glass. An admin no longer reads clinical content routinely; POST /platform/break-glass-sessions opens a short,
-- audited session for ONE patient, and the clinical endpoints accept the admin only while such a session is active (ClinicalAccessPolicy).
-- Purpose codes and the session length are tenant DATA. Nothing clinical is seeded: when a tenant has no purpose rows the service offers built-in
-- generic placeholders marked "verification required - set per facility", and the length defaults to 60 minutes ("verification required").

-- One row per tenant once an admin changes the length (absent = 60 minutes, verification required).
CREATE TABLE platform.break_glass_settings (
    tenant_id        varchar(64)  PRIMARY KEY REFERENCES platform.tenants (tenant_id),
    session_minutes  int          NOT NULL CHECK (session_minutes BETWEEN 5 AND 480),
    updated_by       varchar(120) NOT NULL,
    updated_at       timestamptz  NOT NULL,
    version          bigint       NOT NULL CHECK (version > 0)
);

-- The tenant's purpose codes (replaces the built-in placeholders as soon as one row exists). Disabled rows are kept for history.
CREATE TABLE platform.break_glass_purpose (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    code        varchar(40)  NOT NULL CHECK (code ~ '^[a-z][a-z0-9_]{1,39}$'),
    label_en    varchar(120) NOT NULL,
    label_fr    varchar(120) NOT NULL,
    enabled     boolean      NOT NULL,
    sort_order  int          NOT NULL,
    PRIMARY KEY (tenant_id, code)
);

-- Append-only session log (no update grant: a session simply expires). purpose_text is the admin's own justification (10..1000 characters).
CREATE TABLE platform.break_glass_session (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(64)  NOT NULL,
    patient_id    varchar(64)  NOT NULL,
    facility_id   varchar(64),
    actor_id      varchar(120) NOT NULL,
    actor_roles   varchar(300) NOT NULL,
    purpose_code  varchar(40)  NOT NULL,
    purpose_text  varchar(1000) NOT NULL CHECK (char_length(purpose_text) >= 10),
    started_at    timestamptz  NOT NULL,
    expires_at    timestamptz  NOT NULL CHECK (expires_at > started_at),
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX break_glass_session_actor_idx   ON platform.break_glass_session (tenant_id, actor_id, expires_at DESC);
CREATE INDEX break_glass_session_patient_idx ON platform.break_glass_session (tenant_id, patient_id, started_at DESC);
CREATE INDEX break_glass_session_time_idx    ON platform.break_glass_session (tenant_id, started_at DESC, id DESC);

SELECT platform.enable_tenant_rls('platform.break_glass_settings');
SELECT platform.enable_tenant_rls('platform.break_glass_purpose');
SELECT platform.enable_tenant_rls('platform.break_glass_session');
GRANT SELECT, INSERT, UPDATE ON platform.break_glass_settings TO opes_app;
GRANT SELECT, INSERT, UPDATE ON platform.break_glass_purpose TO opes_app;
GRANT SELECT, INSERT ON platform.break_glass_session TO opes_app;   -- append-only
