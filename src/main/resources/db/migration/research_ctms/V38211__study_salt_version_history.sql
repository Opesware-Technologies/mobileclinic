-- Module 81 study-salt rotation (D1616): rotation replaces the single current row in study_protocol_salts, so a prior salt would be lost and pseudonyms issued under it could no longer be re-derived or audited.
-- The history keeps every version's DERIVATION METADATA (version, who, when) but never the salt value of a retired version: retired pseudonyms stay tied to their version number and are unlinkable by design.
CREATE TABLE research_ctms.study_salt_rotation (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    protocol_id varchar(120) NOT NULL CHECK (btrim(protocol_id) <> ''),
    key_version int          NOT NULL CHECK (key_version >= 1),
    rotated_by  varchar(120) NOT NULL,
    rotated_at  timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, protocol_id, key_version)
);
CREATE INDEX study_salt_rotation_time_idx ON research_ctms.study_salt_rotation (tenant_id, protocol_id, rotated_at DESC);
SELECT platform.enable_tenant_rls('research_ctms.study_salt_rotation');
GRANT SELECT, INSERT ON research_ctms.study_salt_rotation TO opes_app;
