-- Outbound webhooks (API as a product, 7.3). Tenant-scoped, RLS forced. Built on platform.outbox_events (read-only for webhooks).
-- The signing secret is stored ENCRYPTED (AES-GCM, key from configuration, never in the database); the clear value is shown once.
CREATE TABLE platform.webhook_subscriptions (
    tenant_id          varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 uuid          NOT NULL,
    url                varchar(2048) NOT NULL,
    event_types        text[]        NOT NULL,
    description        varchar(500),
    status             varchar(16)   NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'paused', 'disabled')),
    secret_ciphertext  text          NOT NULL,
    secret_fingerprint varchar(16)   NOT NULL,
    version            bigint        NOT NULL DEFAULT 1,
    created_by         varchar(120)  NOT NULL,
    created_at         timestamptz   NOT NULL DEFAULT now(),
    updated_at         timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    CHECK (url LIKE 'https://%'),
    CHECK (cardinality(event_types) > 0)
);

-- Position of the fan-out over the outbox (per tenant). Events older than the first subscription are never back-filled.
CREATE TABLE platform.webhook_cursors (
    tenant_id        varchar(64) PRIMARY KEY REFERENCES platform.tenants (tenant_id),
    last_occurred_at timestamptz NOT NULL,
    last_event_id    varchar(64) NOT NULL,
    updated_at       timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE platform.webhook_deliveries (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id               uuid         NOT NULL,
    subscription_id  uuid         NOT NULL,
    event_id         varchar(64)  NOT NULL,
    event_type       varchar(120) NOT NULL,
    status           varchar(16)  NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'delivered', 'retrying', 'dead')),
    attempt_count    int          NOT NULL DEFAULT 0,
    cycle_attempts   int          NOT NULL DEFAULT 0,
    next_attempt_at  timestamptz,
    last_status_code int,
    last_error       varchar(300),
    created_at       timestamptz  NOT NULL DEFAULT now(),
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, subscription_id) REFERENCES platform.webhook_subscriptions (tenant_id, id),
    UNIQUE (tenant_id, subscription_id, event_id)
);
CREATE INDEX webhook_deliveries_due_idx ON platform.webhook_deliveries (tenant_id, next_attempt_at) WHERE status IN ('pending', 'retrying');
CREATE INDEX webhook_deliveries_list_idx ON platform.webhook_deliveries (tenant_id, created_at DESC, id DESC);

-- Append-only delivery log: one row per HTTP attempt (no UPDATE/DELETE for the app role).
CREATE TABLE platform.webhook_delivery_attempts (
    tenant_id    varchar(64) NOT NULL REFERENCES platform.tenants (tenant_id),
    id           uuid        NOT NULL,
    delivery_id  uuid        NOT NULL,
    attempt_no   int         NOT NULL,
    attempted_at timestamptz NOT NULL DEFAULT now(),
    outcome      varchar(16) NOT NULL CHECK (outcome IN ('success', 'failure', 'blocked')),
    status_code  int,
    error        varchar(300),
    duration_ms  int,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, delivery_id) REFERENCES platform.webhook_deliveries (tenant_id, id),
    UNIQUE (tenant_id, delivery_id, attempt_no)
);

SELECT platform.enable_tenant_rls('platform.webhook_subscriptions');
SELECT platform.enable_tenant_rls('platform.webhook_cursors');
SELECT platform.enable_tenant_rls('platform.webhook_deliveries');
SELECT platform.enable_tenant_rls('platform.webhook_delivery_attempts');

GRANT SELECT, INSERT, UPDATE ON platform.webhook_subscriptions TO opes_app;
GRANT SELECT, INSERT, UPDATE ON platform.webhook_cursors TO opes_app;
GRANT SELECT, INSERT, UPDATE ON platform.webhook_deliveries TO opes_app;
GRANT SELECT, INSERT ON platform.webhook_delivery_attempts TO opes_app;
