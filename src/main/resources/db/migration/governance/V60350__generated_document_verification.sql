-- Verifiable documents (audit fix E): every printed document is created on the server first; its print carries the server's verification code and a QR code
-- for https://medicabria.com/verify/<code>. This migration adds:
--   1. a server-computed SHA-256 digest of the document (template, title, patient id, facility, issue date, code, content) set by a trigger on INSERT;
--   2. patient-less financial/HR documents (salary payslip, payroll summary): patient_id / patient_name become nullable;
--   3. the narrowest public verification path: a NOLOGIN, NOBYPASSRLS role opes_doc_verifier with column-level SELECT and SELECT-only policies, and a
--      SECURITY DEFINER function owned by it that returns NO patient data (type, issue date, issuer names, void flag, digest check) for one code;
--   4. per-tenant / per-facility document branding (letterhead fields, logo, watermark) under forced RLS.

ALTER TABLE governance.generated_document ALTER COLUMN patient_id DROP NOT NULL;
ALTER TABLE governance.generated_document ALTER COLUMN patient_name DROP NOT NULL;
ALTER TABLE governance.generated_document ADD COLUMN content_sha256 varchar(64);

CREATE OR REPLACE FUNCTION governance.generated_document_digest(p_template text, p_title text, p_patient text, p_facility text, p_issued text, p_code text, p_content jsonb)
    RETURNS text LANGUAGE sql IMMUTABLE SET search_path = pg_catalog
AS $$ SELECT encode(sha256(convert_to(concat_ws('|', p_template, p_title, coalesce(p_patient, ''), coalesce(p_facility, ''), p_issued, p_code, p_content::text), 'UTF8')), 'hex') $$;

CREATE OR REPLACE FUNCTION governance.generated_document_set_digest() RETURNS trigger LANGUAGE plpgsql SET search_path = pg_catalog
AS $$ BEGIN
    NEW.content_sha256 := governance.generated_document_digest(NEW.template_type, NEW.title, NEW.patient_id, NEW.facility_id, NEW.issued_date, NEW.verification_code, NEW.content_data);
    RETURN NEW;
END $$;
CREATE TRIGGER generated_document_digest BEFORE INSERT ON governance.generated_document FOR EACH ROW EXECUTE FUNCTION governance.generated_document_set_digest();

-- Rows written before this migration (visible to the migration role only if it bypasses RLS; otherwise they stay NULL and verify as digestMatch=false).
UPDATE governance.generated_document SET content_sha256 = governance.generated_document_digest(template_type, title, patient_id, facility_id, issued_date, verification_code, content_data)
 WHERE content_sha256 IS NULL;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'opes_doc_verifier') THEN
        CREATE ROLE opes_doc_verifier NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
    END IF;
END
$$;

GRANT USAGE ON SCHEMA governance, platform TO opes_doc_verifier;
GRANT SELECT (tenant_id, facility_id, template_type, title, patient_id, issued_date, verification_code, content_data, content_sha256, created_at, voided_at, facility_name)
    ON governance.generated_document TO opes_doc_verifier;
GRANT SELECT (tenant_id, facility_id, display_name) ON platform.facilities TO opes_doc_verifier;
GRANT SELECT (tenant_id, display_name) ON platform.tenants TO opes_doc_verifier;
GRANT EXECUTE ON FUNCTION governance.generated_document_digest(text, text, text, text, text, text, jsonb) TO opes_doc_verifier;
CREATE POLICY doc_verifier_read ON governance.generated_document AS PERMISSIVE FOR SELECT TO opes_doc_verifier USING (true);
CREATE POLICY doc_verifier_read ON platform.facilities AS PERMISSIVE FOR SELECT TO opes_doc_verifier USING (true);
CREATE POLICY doc_verifier_read ON platform.tenants AS PERMISSIVE FOR SELECT TO opes_doc_verifier USING (true);

-- One code -> at most one row. An ambiguous code (the same code in two tenants) returns nothing, i.e. "unknown".
CREATE OR REPLACE FUNCTION governance.verify_generated_document(p_code text)
    RETURNS TABLE (template_type text, issued_date text, created_at timestamptz, voided boolean, facility_name text, organisation_name text, content_sha256 text, digest_ok boolean)
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog
AS $$
    WITH m AS (SELECT d.* FROM governance.generated_document d WHERE d.verification_code = p_code LIMIT 2)
    SELECT m.template_type::text, m.issued_date::text, m.created_at, m.voided_at IS NOT NULL,
           coalesce(f.display_name, m.facility_name)::text, t.display_name::text, m.content_sha256::text,
           m.content_sha256 IS NOT NULL AND m.content_sha256 = governance.generated_document_digest(m.template_type, m.title, m.patient_id, m.facility_id, m.issued_date, m.verification_code, m.content_data)
      FROM m
      JOIN platform.tenants t ON t.tenant_id = m.tenant_id
      LEFT JOIN platform.facilities f ON f.tenant_id = m.tenant_id AND f.facility_id = m.facility_id
     WHERE (SELECT count(*) FROM m) = 1
$$;

GRANT opes_doc_verifier TO CURRENT_USER;
GRANT CREATE ON SCHEMA governance TO opes_doc_verifier;
ALTER FUNCTION governance.verify_generated_document(text) OWNER TO opes_doc_verifier;
REVOKE CREATE ON SCHEMA governance FROM opes_doc_verifier;
REVOKE ALL ON FUNCTION governance.verify_generated_document(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION governance.verify_generated_document(text) TO opes_app;
CREATE INDEX generated_document_code_idx ON governance.generated_document (verification_code);

CREATE TABLE governance.document_branding (
    tenant_id          varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id        varchar(64)   NOT NULL,   -- '*' = organisation default
    organisation_name  varchar(200),
    facility_name      varchar(200),
    address            varchar(400),
    phone              varchar(60),
    email              varchar(200),
    tax_id             varchar(80),
    registration_id    varchar(80),
    logo_data_url      text CHECK (logo_data_url IS NULL OR (length(logo_data_url) <= 300000 AND logo_data_url ~ '^data:image/(png|jpeg);base64,[A-Za-z0-9+/=]+$')),
    watermark_text     varchar(80),
    updated_at         timestamptz   NOT NULL,
    updated_by         varchar(120)  NOT NULL,
    version            bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, facility_id)
);
SELECT platform.enable_tenant_rls('governance.document_branding');
GRANT SELECT, INSERT, UPDATE ON governance.document_branding TO opes_app;
