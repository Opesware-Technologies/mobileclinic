-- Platform tables. facility_id is NULLABLE only where noted (organisation-wide).
-- Tenants are created through onboarding by the owner role, never by the app role.

CREATE TABLE platform.tenants (
    tenant_id    varchar(64)  PRIMARY KEY,
    display_name varchar(200) NOT NULL,
    is_demo      boolean      NOT NULL DEFAULT false,
    ai_enabled   boolean      NOT NULL DEFAULT false,  -- AI defaults to DISABLED
    created_at   timestamptz  NOT NULL DEFAULT now()
);

-- facility_id NOT NULL: a facility row is always site-bound.
CREATE TABLE platform.facilities (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id   varchar(64)  NOT NULL,
    display_name  varchar(200) NOT NULL,
    facility_level varchar(40),
    created_at    timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, facility_id)
);

-- Transactional outbox. facility_id nullable (organisation-wide events).
CREATE TABLE platform.outbox_events (
    event_id       uuid         PRIMARY KEY,
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id    varchar(64),
    aggregate_type varchar(80)  NOT NULL,
    aggregate_id   varchar(120) NOT NULL,
    event_type     varchar(120) NOT NULL,
    schema_version int          NOT NULL DEFAULT 1,
    payload        jsonb        NOT NULL,
    occurred_at    timestamptz  NOT NULL DEFAULT now(),
    published_at   timestamptz,
    attempts       int          NOT NULL DEFAULT 0
);
CREATE INDEX outbox_unpublished_idx ON platform.outbox_events (occurred_at) WHERE published_at IS NULL;

-- Idempotency keys for create/payment endpoints. Organisation scoped.
CREATE TABLE platform.idempotency_keys (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    idempotency_key varchar(128) NOT NULL,
    request_hash    varchar(128) NOT NULL,
    response_status int,
    response_body   jsonb,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, idempotency_key)
);

-- Append-only audit log. No patient data in detail (identifiers only).
CREATE TABLE platform.audit_log_entries (
    entry_id    uuid         PRIMARY KEY,
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id varchar(64),
    actor_id    varchar(120) NOT NULL,
    action      varchar(120) NOT NULL,
    entity_type varchar(80),
    entity_id   varchar(120),
    detail      jsonb,
    occurred_at timestamptz  NOT NULL DEFAULT now()
);

SELECT platform.enable_tenant_rls('platform.tenants'); 
SELECT platform.enable_tenant_rls('platform.facilities');
SELECT platform.enable_tenant_rls('platform.outbox_events');
SELECT platform.enable_tenant_rls('platform.idempotency_keys');
SELECT platform.enable_tenant_rls('platform.audit_log_entries');


GRANT SELECT ON platform.tenants TO opes_app;
GRANT SELECT ON platform.facilities TO opes_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON platform.outbox_events TO opes_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON platform.idempotency_keys TO opes_app;
-- Audit log is append-only for the app role.
GRANT SELECT, INSERT ON platform.audit_log_entries TO opes_app;
