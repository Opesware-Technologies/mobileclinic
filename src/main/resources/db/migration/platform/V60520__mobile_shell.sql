-- Mobile app shell (flag api.mobile_practitioner, default OFF): versioned privacy-notice / terms acceptance per user, and patient privacy-rights
-- requests (data export, account deletion) recorded for an administrator to process. Tenant RLS (forced); every query is also filtered by the
-- verified actor, so a user only ever sees their own rows. No PHI is stored here (actor id, versions, request type, free-text note capped at 500).
CREATE TABLE platform.policy_acceptance (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    actor_id     varchar(120) NOT NULL,
    audience     varchar(10)  NOT NULL CHECK (audience IN ('staff', 'patient')),
    version      varchar(40)  NOT NULL CHECK (version ~ '^[A-Za-z0-9._-]{1,40}$'),
    accepted_at  timestamptz  NOT NULL,
    app_version  varchar(40),
    PRIMARY KEY (tenant_id, actor_id, audience, version)
);
SELECT platform.enable_tenant_rls('platform.policy_acceptance');
GRANT SELECT, INSERT ON platform.policy_acceptance TO opes_app;

CREATE TABLE platform.privacy_request (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    request_id    uuid         NOT NULL,
    actor_id      varchar(120) NOT NULL,
    request_type  varchar(10)  NOT NULL CHECK (request_type IN ('export', 'deletion')),
    status        varchar(12)  NOT NULL DEFAULT 'received' CHECK (status IN ('received', 'in_progress', 'completed', 'rejected')),
    note          varchar(500),
    created_at    timestamptz  NOT NULL,
    updated_at    timestamptz  NOT NULL,
    version       bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, request_id)
);
-- at most one open request of each type per user
CREATE UNIQUE INDEX privacy_request_open_uq ON platform.privacy_request (tenant_id, actor_id, request_type) WHERE status IN ('received', 'in_progress');
CREATE INDEX privacy_request_actor_idx ON platform.privacy_request (tenant_id, actor_id, created_at DESC);
SELECT platform.enable_tenant_rls('platform.privacy_request');
GRANT SELECT, INSERT, UPDATE ON platform.privacy_request TO opes_app;
