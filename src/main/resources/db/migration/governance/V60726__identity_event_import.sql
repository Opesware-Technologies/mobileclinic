-- Keycloak sign-in event import (feat/audit-trail, opes.audit.keycloak-import.enabled, default OFF). Per tenant: the read position (Keycloak event time) and a
-- ledger of imported event keys so a re-read window never writes the same LOGIN_FAILED / ACCOUNT_LOCKED / TOKEN_REUSE_DETECTED entry twice.
-- event_key is the Keycloak event id when present, else SHA-256 of (time, type, user, session, error); no IP address, username or e-mail is stored.
CREATE TABLE governance.idp_event_import_cursor (
    tenant_id  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    stream     varchar(10)  NOT NULL CHECK (stream IN ('login', 'admin')),
    last_time  timestamptz  NOT NULL,
    updated_at timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, stream)
);
CREATE TABLE governance.idp_event_import (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    event_key   varchar(80)  NOT NULL CHECK (event_key ~ '^[A-Za-z0-9:_-]{1,80}$'),
    event_time  timestamptz  NOT NULL,
    action      varchar(40)  NOT NULL,
    imported_at timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, event_key)
);
CREATE INDEX idp_event_import_time_idx ON governance.idp_event_import (tenant_id, event_time);
SELECT platform.enable_tenant_rls('governance.idp_event_import_cursor');
SELECT platform.enable_tenant_rls('governance.idp_event_import');
GRANT SELECT, INSERT, UPDATE ON governance.idp_event_import_cursor TO opes_app;
GRANT SELECT, INSERT ON governance.idp_event_import TO opes_app;
