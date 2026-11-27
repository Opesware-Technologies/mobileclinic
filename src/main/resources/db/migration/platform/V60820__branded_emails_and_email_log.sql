-- Branded application e-mails (docs/EMAILS.md).
-- 1. platform.website_inquiry: the outcome of the acknowledgement sent to the SUBMITTER ("We received your request"), separate from notify_* (the sales
--    inbox notice). Existing rows predate the acknowledgement: they are filled SKIPPED, new rows start PENDING. LIMITED = not sent because the same
--    address already received one in the last 10 minutes.
-- 2. platform.email_log: every e-mail the application sends (inquiry notice, acknowledgement, welcome e-mails), with the exact rendered HTML and text,
--    for the SaaS operators' "Email log". PLATFORM-GLOBAL (no tenant_id), forced RLS like platform.website_inquiry; access by transaction-local setting:
--      * app.email_log = 'writer' : the out-of-request mailer inserts a row and records the delivery outcome;
--      * app.platform_actor       : the operators' read (saas_admin / platform_admin, checked by the service first). Read only.
--    Never deleted by the application (no DELETE grant); retention is an operator job (docs/EMAILS.md).

ALTER TABLE platform.website_inquiry
    ADD COLUMN ack_status   varchar(10) NOT NULL DEFAULT 'SKIPPED' CHECK (ack_status IN ('PENDING', 'SENT', 'FAILED', 'SKIPPED', 'LIMITED')),
    ADD COLUMN ack_attempts integer     NOT NULL DEFAULT 0 CHECK (ack_attempts BETWEEN 0 AND 20),
    ADD COLUMN acked_at     timestamptz;
ALTER TABLE platform.website_inquiry ALTER COLUMN ack_status SET DEFAULT 'PENDING';
GRANT UPDATE (ack_status, ack_attempts, acked_at) ON platform.website_inquiry TO opes_app;

CREATE TABLE platform.email_log (
    id           varchar(36)   PRIMARY KEY,
    created_at   timestamptz   NOT NULL,
    kind         varchar(40)   NOT NULL CHECK (kind IN ('inquiry_notice', 'inquiry_ack', 'welcome_tenant_admin', 'welcome_staff')),
    recipient    varchar(254)  NOT NULL,
    cc           varchar(254),
    bcc          varchar(254),
    reply_to     varchar(254),
    subject      varchar(300)  NOT NULL,
    html_body    text          NOT NULL CHECK (octet_length(html_body) <= 262144),
    text_body    text          NOT NULL CHECK (octet_length(text_body) <= 65536),
    language     varchar(2)    NOT NULL CHECK (language IN ('en', 'fr')),
    related_ref  varchar(120),
    status       varchar(10)   NOT NULL CHECK (status IN ('QUEUED', 'SENT', 'FAILED', 'SKIPPED')),
    attempts     integer       NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 20),
    last_error   varchar(300),
    sent_at      timestamptz
);
-- the operators' list, newest first (optionally by status / kind)
CREATE INDEX email_log_created_idx ON platform.email_log (created_at DESC, id DESC);
CREATE INDEX email_log_status_idx ON platform.email_log (status, created_at DESC, id DESC);

ALTER TABLE platform.email_log ENABLE ROW LEVEL SECURITY;
ALTER TABLE platform.email_log FORCE ROW LEVEL SECURITY;
CREATE POLICY email_log_writer ON platform.email_log AS PERMISSIVE FOR ALL TO opes_app
    USING (current_setting('app.email_log', true) = 'writer') WITH CHECK (current_setting('app.email_log', true) = 'writer');
CREATE POLICY email_log_platform_read ON platform.email_log AS PERMISSIVE FOR SELECT TO opes_app
    USING (NULLIF(current_setting('app.platform_actor', true), '') IS NOT NULL);

GRANT SELECT, INSERT ON platform.email_log TO opes_app;
GRANT UPDATE (status, attempts, last_error, sent_at) ON platform.email_log TO opes_app;
