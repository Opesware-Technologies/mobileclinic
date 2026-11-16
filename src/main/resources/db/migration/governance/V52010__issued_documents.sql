-- Module 93 Document, Print & Verification: rendered documents with a verification code.
-- Basis (verification required, from memory): SHA-256 per NIST FIPS 180-4 (content digest); QR Code symbology per ISO/IEC 18004:2015 (the QR image is drawn by the client from the verification code);
-- electronic-record integrity in the spirit of ISO 15489-1:2016 (records management). Rules are 'pending' in docs/CERTIFICATION_REGISTER.md.
-- The template text and the values are supplied by the clinic; no template wording is built in. The verification code is random (128 bit), the digest covers the exact rendered text.
CREATE TABLE governance.issued_document (
    tenant_id         varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id                varchar(120)  NOT NULL,
    facility_id       varchar(64)   NOT NULL,
    kind              varchar(60)   NOT NULL CHECK (kind ~ '^[a-z][a-z0-9_]{0,59}$'),
    template_ref      varchar(120)  NOT NULL CHECK (btrim(template_ref) <> ''),
    rendered_text     varchar(50000) NOT NULL CHECK (btrim(rendered_text) <> ''),
    content_sha256    char(64)      NOT NULL CHECK (content_sha256 ~ '^[0-9a-f]{64}$'),
    verification_code varchar(40)   NOT NULL,
    status            varchar(10)   NOT NULL CHECK (status IN ('issued', 'revoked')),
    issued_by         varchar(120)  NOT NULL,
    issued_at         timestamptz   NOT NULL,
    revoked_by        varchar(120),
    revoked_at        timestamptz,
    revocation_reason varchar(500),
    version           bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK ((status = 'revoked') = (revoked_by IS NOT NULL AND revoked_at IS NOT NULL AND revocation_reason IS NOT NULL))
);
CREATE UNIQUE INDEX issued_document_code_idx ON governance.issued_document (tenant_id, verification_code);
CREATE INDEX issued_document_page_idx ON governance.issued_document (tenant_id, facility_id, issued_at DESC, id DESC);
-- every verification attempt (found or not) is kept, insert-only
CREATE TABLE governance.document_verification_log (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    document_id varchar(120),
    outcome     varchar(12)  NOT NULL CHECK (outcome IN ('valid', 'revoked', 'not_found', 'mismatch')),
    verified_by varchar(120) NOT NULL,
    verified_at timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX document_verification_log_idx ON governance.document_verification_log (tenant_id, verified_at DESC, id DESC);
SELECT platform.enable_tenant_rls('governance.issued_document');
SELECT platform.enable_tenant_rls('governance.document_verification_log');
GRANT SELECT, INSERT, UPDATE ON governance.issued_document TO opes_app;       -- revoked, never deleted
GRANT SELECT, INSERT ON governance.document_verification_log TO opes_app;     -- append-only
