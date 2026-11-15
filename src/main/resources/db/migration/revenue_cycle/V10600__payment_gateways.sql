-- Module 53 remainders (D400-D409): mobile-money gateway configuration records and the append-only gateway log.
-- Ported from offlineSqlEngine.ts getPaymentGateways/updatePaymentGateway/getGatewayLogs/recordGatewayLog/pingGateway.
-- NO secret is ever stored: only a REFERENCE (name in the secret store) per key. Nothing is seeded (TS seeded merchant codes/endpoints).
CREATE TABLE revenue_cycle.payment_gateway (
    tenant_id             varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                    varchar(120) NOT NULL,
    provider              varchar(20)  NOT NULL CHECK (provider IN ('MTN MoMo', 'Orange Money')),
    environment           varchar(12)  NOT NULL CHECK (environment IN ('sandbox', 'production')),
    api_endpoint          varchar(300) NOT NULL CHECK (api_endpoint LIKE 'https://%'),
    merchant_code         varchar(80)  NOT NULL CHECK (btrim(merchant_code) <> ''),
    callback_webhook_url  varchar(300) NOT NULL CHECK (callback_webhook_url LIKE 'https://%'),
    currency              varchar(3)   NOT NULL DEFAULT 'XAF' CHECK (currency = 'XAF'),
    scopes                text[]       NOT NULL CHECK (cardinality(scopes) >= 1 AND scopes <@ ARRAY['hospital_collection', 'platform_subscription']::text[]),
    active                boolean      NOT NULL DEFAULT false,
    disbursement_enabled  boolean      NOT NULL DEFAULT false,
    primary_key_ref       varchar(120),
    secondary_key_ref     varchar(120),
    last_ping_status      varchar(10)  CHECK (last_ping_status IN ('healthy', 'degraded', 'offline')),
    last_ping_at          timestamptz,
    created_by_actor      varchar(120) NOT NULL,
    created_at            timestamptz  NOT NULL,
    updated_at            timestamptz  NOT NULL,
    version               bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT payment_gateway_active_needs_key CHECK (NOT active OR primary_key_ref IS NOT NULL)
);
CREATE UNIQUE INDEX payment_gateway_provider_env_uq ON revenue_cycle.payment_gateway (tenant_id, provider, environment);

-- Append-only (TS kept only the newest 50 in a browser array: truncation is dropped, the list API is bounded instead).
CREATE TABLE revenue_cycle.gateway_log (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    seq                bigint       GENERATED ALWAYS AS IDENTITY,
    id                 varchar(120) NOT NULL,
    provider           varchar(20)  NOT NULL CHECK (provider IN ('MTN MoMo', 'Orange Money')),
    scope              varchar(30)  NOT NULL CHECK (scope IN ('hospital_collection', 'platform_subscription')),
    endpoint           varchar(300) NOT NULL CHECK (btrim(endpoint) <> ''),
    http_status        smallint     NOT NULL CHECK (http_status BETWEEN 100 AND 599),
    phone_masked       varchar(40)  NOT NULL,
    amount_xaf         bigint       NOT NULL CHECK (amount_xaf >= 0),
    reference          varchar(120) NOT NULL CHECK (btrim(reference) <> ''),
    transaction_status varchar(12)  NOT NULL CHECK (transaction_status IN ('SUCCESSFUL', 'PENDING', 'FAILED')),
    response_snippet   varchar(500) NOT NULL DEFAULT '',
    recorded_by_actor  varchar(120) NOT NULL,
    created_at         timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX gateway_log_seq_idx ON revenue_cycle.gateway_log (tenant_id, seq DESC);

SELECT platform.enable_tenant_rls('revenue_cycle.payment_gateway');
SELECT platform.enable_tenant_rls('revenue_cycle.gateway_log');
GRANT SELECT, INSERT, UPDATE ON revenue_cycle.payment_gateway TO opes_app;   -- deactivated, never deleted
GRANT SELECT, INSERT ON revenue_cycle.gateway_log TO opes_app;               -- append-only trail
