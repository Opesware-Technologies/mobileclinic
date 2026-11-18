-- Module 77 Committees, Policies & Document Control: controlled policy documents, review dates and staff read-receipts.
-- Basis (verification required, written from memory of the published text): ISO 9001:2015 clause 7.5.2-7.5.3 (documented information: creating, updating, control of versions, review and approval)
-- and ISO 15189:2022 clause 8.3 (control of management system documentation). Every rule is listed 'pending' in docs/CERTIFICATION_REGISTER.md.
-- No review interval is built in: the interval in days is typed per document by the policy owner (configurable, required, no default).
CREATE TABLE governance.policy_document (
    tenant_id            varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id                   varchar(120)  NOT NULL,
    title                varchar(200)  NOT NULL CHECK (btrim(title) <> ''),
    body                 varchar(20000) NOT NULL CHECK (btrim(body) <> ''),
    owner_id             varchar(120)  NOT NULL CHECK (btrim(owner_id) <> ''),
    review_interval_days integer       NOT NULL CHECK (review_interval_days BETWEEN 1 AND 3660),
    doc_version          integer       NOT NULL CHECK (doc_version >= 1),
    status               varchar(12)   NOT NULL CHECK (status IN ('draft', 'published', 'retired')),
    published_at         timestamptz,
    published_by         varchar(120),
    next_review_date     date,
    created_by           varchar(120)  NOT NULL,
    created_at           timestamptz   NOT NULL,
    updated_at           timestamptz   NOT NULL,
    version              bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK ((status = 'published') = (published_at IS NOT NULL AND published_by IS NOT NULL AND next_review_date IS NOT NULL) OR status IN ('draft', 'retired'))
);
CREATE INDEX policy_document_page_idx ON governance.policy_document (tenant_id, created_at DESC, id DESC);
CREATE INDEX policy_document_review_idx ON governance.policy_document (tenant_id, next_review_date) WHERE status = 'published';

-- insert-only: one receipt per staff member per document version; a revision needs a fresh receipt
CREATE TABLE governance.policy_read_receipt (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    policy_id    varchar(120) NOT NULL,
    doc_version  integer      NOT NULL,
    staff_id     varchar(120) NOT NULL,
    acknowledged_at timestamptz NOT NULL,
    PRIMARY KEY (tenant_id, policy_id, doc_version, staff_id),
    FOREIGN KEY (tenant_id, policy_id) REFERENCES governance.policy_document (tenant_id, id)
);
CREATE INDEX policy_read_receipt_staff_idx ON governance.policy_read_receipt (tenant_id, staff_id, acknowledged_at DESC);

SELECT platform.enable_tenant_rls('governance.policy_document');
SELECT platform.enable_tenant_rls('governance.policy_read_receipt');
GRANT SELECT, INSERT, UPDATE ON governance.policy_document TO opes_app;      -- retired, never deleted
GRANT SELECT, INSERT ON governance.policy_read_receipt TO opes_app;          -- append-only
