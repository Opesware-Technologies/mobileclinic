-- Provider adapters (MTN MoMo Collection, Orange Money Web Payment). A collection is the REQUEST to a provider; it is NOT a payment.
-- A revenue_cycle.payment is only recorded when the provider confirms (server-to-server status query) and then links back here. The database refuses 'successful'
-- without both the payment and the provider's own transaction id, so a success can never be written without a provider confirmation reference.
CREATE TABLE revenue_cycle.payment_collection (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id               varchar(120) NOT NULL,                 -- also the provider reference (MTN X-Reference-Id, Orange order_id)
    facility_id      varchar(64),
    invoice_id       varchar(120) NOT NULL,
    provider         varchar(20)  NOT NULL CHECK (provider IN ('MTN MoMo', 'Orange Money')),
    amount           bigint       NOT NULL CHECK (amount > 0),
    currency         varchar(3)   NOT NULL,
    payer_masked     varchar(40)  NOT NULL,                  -- never the full number
    status           varchar(12)  NOT NULL CHECK (status IN ('pending', 'successful', 'failed', 'expired', 'review')),
    provider_token   varchar(200),                           -- Orange pay_token (needed to query the status)
    notif_token_hash varchar(64),                            -- sha256 of the callback token the provider echoes (Orange notif_token)
    payment_url      varchar(500),
    provider_txn_id  varchar(120),
    failure_reason   varchar(200),
    payment_id       varchar(120),
    requested_by     varchar(120) NOT NULL,
    requested_at     timestamptz  NOT NULL,
    updated_at       timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, invoice_id) REFERENCES revenue_cycle.invoice (tenant_id, id),
    FOREIGN KEY (tenant_id, payment_id) REFERENCES revenue_cycle.payment (tenant_id, id),
    CONSTRAINT payment_collection_success_needs_proof CHECK (status <> 'successful' OR (payment_id IS NOT NULL AND provider_txn_id IS NOT NULL AND btrim(provider_txn_id) <> ''))
);
CREATE INDEX payment_collection_invoice_idx ON revenue_cycle.payment_collection (tenant_id, invoice_id, requested_at DESC);
CREATE INDEX payment_collection_pending_idx ON revenue_cycle.payment_collection (tenant_id, status, requested_at) WHERE status IN ('pending', 'review');
CREATE UNIQUE INDEX payment_collection_txn_uq ON revenue_cycle.payment_collection (tenant_id, provider, provider_txn_id) WHERE provider_txn_id IS NOT NULL;

-- Replay protection for provider callbacks: one row per accepted callback (hash of timestamp+body or of the callback identity).
CREATE TABLE revenue_cycle.provider_webhook_event (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    event_key   varchar(64)  NOT NULL,
    provider    varchar(20)  NOT NULL,
    received_at timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, event_key)
);
CREATE INDEX provider_webhook_event_age_idx ON revenue_cycle.provider_webhook_event (tenant_id, received_at);

SELECT platform.enable_tenant_rls('revenue_cycle.payment_collection');
SELECT platform.enable_tenant_rls('revenue_cycle.provider_webhook_event');
GRANT SELECT, INSERT, UPDATE ON revenue_cycle.payment_collection TO opes_app;      -- one forward update (pending -> terminal); never deleted
GRANT SELECT, INSERT ON revenue_cycle.provider_webhook_event TO opes_app;          -- append-only
