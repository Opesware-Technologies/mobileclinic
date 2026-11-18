-- Module 4: electronic signature records. Append-only and tamper-evident: a per-tenant SHA-256 hash chain (record_hash covers prev_hash and every signed field),
-- UPDATE and DELETE are blocked by trigger and not granted. Elements follow US ESIGN Act (15 U.S.C. 7001, s.101(c)/s.106(5)) and UETA s.2(8)/s.5/s.9: intent to sign,
-- consent to do business electronically, association of the signature with the record (document hash), attribution to the authenticated signer.
-- Level is recorded per eIDAS (EU 910/2014) Art.3(10) 'simple' or Art.26 'advanced' (advanced only when the signer's session was MFA-verified); qualified (Art.3(12)) is never claimed.
CREATE TABLE governance.e_signature (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    seq             bigint       GENERATED ALWAYS AS IDENTITY,
    id              varchar(120) NOT NULL,
    document_type   varchar(60)  NOT NULL CHECK (btrim(document_type) <> ''),
    document_ref    varchar(200) NOT NULL CHECK (btrim(document_ref) <> ''),
    document_hash   char(64)     NOT NULL CHECK (document_hash ~ '^[0-9a-f]{64}$'),
    signer_id       varchar(120) NOT NULL,
    signer_roles    varchar(300) NOT NULL,
    intent_text     varchar(500) NOT NULL CHECK (length(btrim(intent_text)) >= 10),
    consent_electronic boolean   NOT NULL CHECK (consent_electronic),
    signature_level varchar(10)  NOT NULL CHECK (signature_level IN ('simple', 'advanced')),
    signed_at       timestamptz  NOT NULL,
    prev_hash       char(64)     NOT NULL,
    record_hash     char(64)     NOT NULL,
    PRIMARY KEY (tenant_id, id),
    UNIQUE (tenant_id, seq)
);
CREATE INDEX e_signature_doc_idx ON governance.e_signature (tenant_id, document_ref, seq);
CREATE INDEX e_signature_list_idx ON governance.e_signature (tenant_id, seq DESC);
CREATE FUNCTION governance.e_signature_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'electronic signature records are append-only (% on %)', TG_OP, TG_TABLE_NAME USING ERRCODE = '23514'; END $$;
CREATE TRIGGER e_signature_immutable BEFORE UPDATE OR DELETE ON governance.e_signature FOR EACH ROW EXECUTE FUNCTION governance.e_signature_immutable();
SELECT platform.enable_tenant_rls('governance.e_signature');
GRANT SELECT, INSERT ON governance.e_signature TO opes_app;
