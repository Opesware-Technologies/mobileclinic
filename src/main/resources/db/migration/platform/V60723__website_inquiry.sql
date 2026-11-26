-- Public website form intake (https://medicabria.com: contact, cloud SaaS consultation, on-premise proposal, custom-build scoping, facility sign-up request).
-- PLATFORM-GLOBAL data (no tenant_id): a prospect is not a clinic yet. Unauthenticated WRITES, so the database holds the line on its own:
--   * every submission is stored FIRST (status NEW) and only then e-mailed to the sales inbox; mail delivery is tracked in notify_* columns;
--   * the submitter is never stored as an address: submitter_hash is a salted SHA-256 (HMAC) of the client address, computed by the service;
--   * structured extras (sign-up form fields, budget, beds, sites, mobile app) live in details (a flat JSON object of scalars);
--   * nothing is ever deleted by the application (no DELETE grant).
-- Access is by transaction-local setting, never unconditional (RlsCoverageTest):
--   * app.website_intake = 'public' : insert a NEW, not-yet-notified row only (no read);
--   * app.website_intake = 'mailer' : the out-of-request notifier records the delivery outcome;
--   * app.platform_actor            : the operators' list and the NEW -> HANDLED decision (saas_admin / platform_admin, checked by the service first).

CREATE TABLE platform.website_inquiry (
    id               varchar(36)   PRIMARY KEY,
    reference_code   varchar(20)   NOT NULL UNIQUE CHECK (reference_code ~ '^(INQ|ONP|ENT|SAS|MED)-[0-9]{4}-[0-9]{6}$'),
    kind             varchar(24)   NOT NULL CHECK (kind IN ('general_contact', 'cloud_saas', 'on_premise_perpetual', 'custom_enterprise', 'signup_request')),
    full_name        varchar(120)  NOT NULL CHECK (char_length(btrim(full_name)) BETWEEN 2 AND 120),
    email            varchar(254)  NOT NULL CHECK (email ~ '^[^\s@]+@[^\s@]+\.[^\s@]+$'),
    organization     varchar(200)  NOT NULL CHECK (char_length(btrim(organization)) BETWEEN 1 AND 200),
    facility_type    varchar(60),
    message          varchar(4000),
    details          jsonb         NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(details) = 'object' AND octet_length(details::text) <= 8000),
    status           varchar(10)   NOT NULL DEFAULT 'NEW' CHECK (status IN ('NEW', 'HANDLED')),
    submitter_hash   char(64)      NOT NULL CHECK (submitter_hash ~ '^[0-9a-f]{64}$'),
    created_at       timestamptz   NOT NULL,
    handled_by       varchar(120),
    handled_at       timestamptz,
    notify_status    varchar(10)   NOT NULL DEFAULT 'PENDING' CHECK (notify_status IN ('PENDING', 'SENT', 'FAILED', 'SKIPPED')),
    notify_attempts  integer       NOT NULL DEFAULT 0 CHECK (notify_attempts BETWEEN 0 AND 20),
    notified_at      timestamptz,
    version          bigint        NOT NULL DEFAULT 1,
    CONSTRAINT website_inquiry_handled_ck CHECK ((status = 'HANDLED') = (handled_at IS NOT NULL) AND (handled_at IS NULL) = (handled_by IS NULL))
);
-- the operators' queue, newest first
CREATE INDEX website_inquiry_status_idx ON platform.website_inquiry (status, created_at DESC, id DESC);

ALTER TABLE platform.website_inquiry ENABLE ROW LEVEL SECURITY;
ALTER TABLE platform.website_inquiry FORCE ROW LEVEL SECURITY;
CREATE POLICY website_inquiry_public_submit ON platform.website_inquiry AS PERMISSIVE FOR INSERT TO opes_app
    WITH CHECK (current_setting('app.website_intake', true) = 'public' AND status = 'NEW' AND handled_by IS NULL AND handled_at IS NULL
                AND notify_status = 'PENDING' AND notify_attempts = 0 AND notified_at IS NULL AND version = 1);
CREATE POLICY website_inquiry_mailer ON platform.website_inquiry AS PERMISSIVE FOR ALL TO opes_app
    USING (current_setting('app.website_intake', true) = 'mailer') WITH CHECK (current_setting('app.website_intake', true) = 'mailer');
CREATE POLICY website_inquiry_platform ON platform.website_inquiry AS PERMISSIVE FOR ALL TO opes_app
    USING (NULLIF(current_setting('app.platform_actor', true), '') IS NOT NULL) WITH CHECK (NULLIF(current_setting('app.platform_actor', true), '') IS NOT NULL);

GRANT SELECT, INSERT ON platform.website_inquiry TO opes_app;
GRANT UPDATE (status, handled_by, handled_at, notify_status, notify_attempts, notified_at, version) ON platform.website_inquiry TO opes_app;
