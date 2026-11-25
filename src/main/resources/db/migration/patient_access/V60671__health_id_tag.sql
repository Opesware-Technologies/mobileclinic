-- NFC patient health ID tags (OPES Health Network patient ID). A tag carries ONE NDEF record holding an opaque signed token
-- v1.<healthIdRef>.<keyId>.<sig>; never a name, date of birth or clinic number. Only the random 128-bit health_id_ref and the signing key id are stored
-- (the token is re-derived with the per-deployment key OPES_NFC_TAG_KEY). One ACTIVE tag per patient: issuing a new tag revokes the previous one; a lost tag is
-- revoked server-side. Resolve: POST /api/v1/patient-access/health-id-tags/resolve. Flag api.mobile_practitioner (default OFF). Revoked rows are kept (no DELETE grant).
CREATE TABLE patient_access.health_id_tag (
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id             varchar(64)  NOT NULL,
    health_id_ref  varchar(32)  NOT NULL CHECK (health_id_ref ~ '^[A-Za-z0-9_-]{22}$'),
    key_id         varchar(16)  NOT NULL CHECK (key_id ~ '^[a-z0-9]{1,16}$'),
    patient_id     varchar(120) NOT NULL,
    facility_id    varchar(64),
    issued_by      varchar(120) NOT NULL,
    issued_at      timestamptz  NOT NULL,
    expires_at     timestamptz,
    revoked_at     timestamptz,
    revoked_by     varchar(120),
    revoke_reason  varchar(20)  CHECK (revoke_reason IS NULL OR revoke_reason IN ('lost', 'damaged', 'replaced', 'other')),
    version        bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, patient_id) REFERENCES patient_access.patient (tenant_id, id),
    CONSTRAINT health_id_tag_revoke_complete CHECK ((revoked_at IS NULL) = (revoked_by IS NULL)),
    CONSTRAINT health_id_tag_expiry_after_issue CHECK (expires_at IS NULL OR expires_at > issued_at)
);
CREATE UNIQUE INDEX health_id_tag_ref_uq ON patient_access.health_id_tag (tenant_id, health_id_ref);
CREATE UNIQUE INDEX health_id_tag_one_active ON patient_access.health_id_tag (tenant_id, patient_id) WHERE revoked_at IS NULL;
CREATE INDEX health_id_tag_patient_idx ON patient_access.health_id_tag (tenant_id, patient_id, issued_at DESC, id DESC);
SELECT platform.enable_tenant_rls('patient_access.health_id_tag');
GRANT SELECT, INSERT, UPDATE ON patient_access.health_id_tag TO opes_app;
