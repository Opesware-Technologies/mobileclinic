-- "Continue on another device" (flag api.mobile_practitioner, default OFF). Pairing NEVER signs anyone in: both devices must already be signed in as the
-- same user of the same tenant. Pattern: WhatsApp Web style QR / typed code plus number matching (RFC 8628 user code + a 2-digit match number).
-- Codes and match numbers are stored ONLY as SHA-256 hashes. Tenant RLS forced; every query is also bound to the verified actor. No DELETE grant:
-- rows end by status / revocation / expiry, so the trail stays complete.

CREATE TABLE platform.handoff_pairing (
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id             uuid         NOT NULL,
    actor_id       varchar(120) NOT NULL,
    facility_id    varchar(64),
    code_hash      char(64)     NOT NULL CHECK (code_hash ~ '^[0-9a-f]{64}$'),
    match_hash     char(64)     NOT NULL CHECK (match_hash ~ '^[0-9a-f]{64}$'),
    status         varchar(10)  NOT NULL CHECK (status IN ('pending', 'claimed', 'approved', 'denied', 'burned')),
    failed_claims  smallint     NOT NULL DEFAULT 0 CHECK (failed_claims >= 0),
    pc_browser     varchar(60),
    pc_os          varchar(60),
    pc_ip          varchar(64),
    pc_session_id  varchar(128),
    phone_label    varchar(80),
    created_at     timestamptz  NOT NULL,
    expires_at     timestamptz  NOT NULL,
    claimed_at     timestamptz,
    decided_at     timestamptz,
    link_id        uuid,
    version        bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT handoff_pairing_expiry CHECK (expires_at > created_at),
    CONSTRAINT handoff_pairing_approved_link CHECK ((status = 'approved') = (link_id IS NOT NULL))
);
CREATE INDEX handoff_pairing_code_idx ON platform.handoff_pairing (tenant_id, code_hash);
CREATE INDEX handoff_pairing_actor_idx ON platform.handoff_pairing (tenant_id, actor_id, created_at DESC, id DESC);
SELECT platform.enable_tenant_rls('platform.handoff_pairing');
GRANT SELECT, INSERT, UPDATE ON platform.handoff_pairing TO opes_app;

CREATE TABLE platform.device_link (
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id             uuid         NOT NULL,
    actor_id       varchar(120) NOT NULL,
    pairing_id     uuid         NOT NULL,
    facility_id    varchar(64),
    pc_browser     varchar(60),
    pc_os          varchar(60),
    pc_ip          varchar(64),
    pc_session_id  varchar(128),
    phone_label    varchar(80),
    created_at     timestamptz  NOT NULL,
    expires_at     timestamptz  NOT NULL,
    revoked_at     timestamptz,
    revoke_reason  varchar(20)  CHECK (revoke_reason IS NULL OR revoke_reason IN ('user', 'sign_out')),
    version        bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, pairing_id) REFERENCES platform.handoff_pairing (tenant_id, id),
    CONSTRAINT device_link_revoked_reason CHECK ((revoked_at IS NULL) = (revoke_reason IS NULL))
);
CREATE INDEX device_link_actor_idx ON platform.device_link (tenant_id, actor_id, created_at DESC, id DESC);
SELECT platform.enable_tenant_rls('platform.device_link');
GRANT SELECT, INSERT, UPDATE ON platform.device_link TO opes_app;

CREATE TABLE platform.handoff_transfer (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id               uuid         NOT NULL,
    actor_id         varchar(120) NOT NULL,
    link_id          uuid         NOT NULL,
    target           varchar(5)   NOT NULL CHECK (target IN ('pc', 'phone')),
    resource_type    varchar(20)  NOT NULL CHECK (resource_type IN ('encounter', 'treatment', 'progress_note')),
    resource_id      varchar(120) NOT NULL,
    resource_version bigint       NOT NULL CHECK (resource_version >= 0),
    step             varchar(60)  CHECK (step IS NULL OR step ~ '^[a-z0-9_-]{1,60}$'),
    facility_id      varchar(64),
    created_at       timestamptz  NOT NULL,
    expires_at       timestamptz  NOT NULL,
    accepted_at      timestamptz,
    version          bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, link_id) REFERENCES platform.device_link (tenant_id, id)
);
CREATE INDEX handoff_transfer_actor_idx ON platform.handoff_transfer (tenant_id, actor_id, created_at DESC, id DESC);
SELECT platform.enable_tenant_rls('platform.handoff_transfer');
GRANT SELECT, INSERT, UPDATE ON platform.handoff_transfer TO opes_app;
