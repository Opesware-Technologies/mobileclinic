-- Public reader feedback on the static news / white-paper articles (https://medicabria.com/news/<slug>): 1-5 star ratings and moderated comments.
-- PLATFORM-GLOBAL data (no tenant_id): the articles belong to the platform owner, not to any clinic. The only unauthenticated WRITES of the system,
-- so the database holds the line on its own, whatever the application does:
--   * platform.article_comment : a reader's comment, PENDING until a platform operator approves it. Plain text only (never rendered as HTML).
--                                The optional e-mail is WRITE-ONLY for the application role: no SELECT privilege on that column, so no query of
--                                the application (public or operator) can ever return it.
--   * platform.article_rating  : one row per (article, reader); a re-rating replaces the stars.
-- A reader is never stored as an address: reader_hash is a salted SHA-256 (HMAC) of client address + user agent + slug, computed by the service.
-- Access is by transaction-local setting, never unconditional (RlsCoverageTest):
--   * app.article_feedback = 'public' (bound by the public service for one transaction): read APPROVED comments, submit PENDING ones, read/write ratings.
--   * app.platform_actor (bound by the service after the saas_admin / platform_admin role check, same trust boundary as the control plane): moderate.
-- Nothing is ever deleted by the application (no DELETE grant); a rejected comment stays as evidence of the decision.

CREATE TABLE platform.article_comment (
    id           varchar(36)   PRIMARY KEY,
    slug         varchar(80)   NOT NULL CHECK (slug ~ '^[a-z0-9-]{3,80}$'),
    author_name  varchar(80)   NOT NULL CHECK (char_length(btrim(author_name)) BETWEEN 1 AND 80),
    email        varchar(254),
    body         varchar(2000) NOT NULL CHECK (char_length(btrim(body)) BETWEEN 2 AND 2000),
    status       varchar(10)   NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    reader_hash  char(64)      NOT NULL CHECK (reader_hash ~ '^[0-9a-f]{64}$'),
    created_at   timestamptz   NOT NULL,
    decided_by   varchar(120),
    decided_at   timestamptz,
    version      bigint        NOT NULL DEFAULT 1,
    CONSTRAINT article_comment_decision_ck CHECK ((status = 'PENDING') = (decided_at IS NULL) AND (decided_at IS NULL) = (decided_by IS NULL))
);
-- the public page: approved comments of one article, newest first
CREATE INDEX article_comment_public_idx ON platform.article_comment (slug, created_at DESC, id DESC) WHERE status = 'APPROVED';
-- the moderation queue
CREATE INDEX article_comment_status_idx ON platform.article_comment (status, created_at DESC, id DESC);

CREATE TABLE platform.article_rating (
    slug         varchar(80)   NOT NULL CHECK (slug ~ '^[a-z0-9-]{3,80}$'),
    reader_hash  char(64)      NOT NULL CHECK (reader_hash ~ '^[0-9a-f]{64}$'),
    stars        smallint      NOT NULL CHECK (stars BETWEEN 1 AND 5),
    created_at   timestamptz   NOT NULL,
    updated_at   timestamptz   NOT NULL,
    PRIMARY KEY (slug, reader_hash)
);

ALTER TABLE platform.article_comment ENABLE ROW LEVEL SECURITY;
ALTER TABLE platform.article_comment FORCE ROW LEVEL SECURITY;
ALTER TABLE platform.article_rating ENABLE ROW LEVEL SECURITY;
ALTER TABLE platform.article_rating FORCE ROW LEVEL SECURITY;

-- public scope: only approved comments are visible; a submission can only ever be a fresh PENDING row
CREATE POLICY article_comment_public_read ON platform.article_comment AS PERMISSIVE FOR SELECT TO opes_app
    USING (current_setting('app.article_feedback', true) = 'public' AND status = 'APPROVED');
CREATE POLICY article_comment_public_submit ON platform.article_comment AS PERMISSIVE FOR INSERT TO opes_app
    WITH CHECK (current_setting('app.article_feedback', true) = 'public' AND status = 'PENDING' AND decided_by IS NULL AND decided_at IS NULL AND version = 1);
-- operator scope: the moderation queue and decisions
CREATE POLICY article_comment_platform ON platform.article_comment AS PERMISSIVE FOR ALL TO opes_app
    USING (NULLIF(current_setting('app.platform_actor', true), '') IS NOT NULL) WITH CHECK (NULLIF(current_setting('app.platform_actor', true), '') IS NOT NULL);
CREATE POLICY article_rating_public ON platform.article_rating AS PERMISSIVE FOR ALL TO opes_app
    USING (current_setting('app.article_feedback', true) = 'public') WITH CHECK (current_setting('app.article_feedback', true) = 'public');

-- e-mail is insert-only: never readable by the application role; only the decision columns may change
GRANT SELECT (id, slug, author_name, body, status, reader_hash, created_at, decided_by, decided_at, version) ON platform.article_comment TO opes_app;
GRANT INSERT ON platform.article_comment TO opes_app;
GRANT UPDATE (status, decided_by, decided_at, version) ON platform.article_comment TO opes_app;
GRANT SELECT, INSERT, UPDATE ON platform.article_rating TO opes_app;
