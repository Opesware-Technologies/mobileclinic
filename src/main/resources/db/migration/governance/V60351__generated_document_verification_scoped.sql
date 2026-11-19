-- Tighten the public document verification path (V60350). The verifier role's read policies were unconditional (USING true); they now admit only
-- the rows tied to the one verification code being checked in the current transaction (set by the verification function itself), so the role can
-- never enumerate tenants, facilities or documents. The digest helper is no longer executable by PUBLIC, and the verification function reads named
-- columns only (the role holds column-level SELECT, so SELECT * was denied).

DROP POLICY IF EXISTS doc_verifier_read ON governance.generated_document;
DROP POLICY IF EXISTS doc_verifier_read ON platform.facilities;
DROP POLICY IF EXISTS doc_verifier_read ON platform.tenants;

CREATE POLICY doc_verifier_read ON governance.generated_document AS PERMISSIVE FOR SELECT TO opes_doc_verifier
    USING (verification_code = nullif(current_setting('opes.verify_code', true), ''));
CREATE POLICY doc_verifier_read ON platform.tenants AS PERMISSIVE FOR SELECT TO opes_doc_verifier
    USING (tenant_id IN (SELECT d.tenant_id FROM governance.generated_document d WHERE d.verification_code = nullif(current_setting('opes.verify_code', true), '')));
CREATE POLICY doc_verifier_read ON platform.facilities AS PERMISSIVE FOR SELECT TO opes_doc_verifier
    USING (tenant_id IN (SELECT d.tenant_id FROM governance.generated_document d WHERE d.verification_code = nullif(current_setting('opes.verify_code', true), '')));

REVOKE ALL ON FUNCTION governance.generated_document_digest(text, text, text, text, text, text, jsonb) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION governance.generated_document_digest(text, text, text, text, text, text, jsonb) TO opes_app, opes_doc_verifier;

CREATE OR REPLACE FUNCTION governance.verify_generated_document(p_code text)
    RETURNS TABLE (template_type text, issued_date text, created_at timestamptz, voided boolean, facility_name text, organisation_name text, content_sha256 text, digest_ok boolean)
    LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = pg_catalog
AS $$
BEGIN
    IF p_code IS NULL OR p_code = '' THEN RETURN; END IF;
    PERFORM set_config('opes.verify_code', p_code, true);
    RETURN QUERY
    WITH m AS (SELECT d.tenant_id, d.facility_id, d.template_type, d.title, d.patient_id, d.issued_date, d.verification_code, d.content_data,
                      d.content_sha256, d.created_at, d.voided_at, d.facility_name
                 FROM governance.generated_document d WHERE d.verification_code = p_code LIMIT 2)
    SELECT m.template_type::text, m.issued_date::text, m.created_at, m.voided_at IS NOT NULL,
           coalesce(f.display_name, m.facility_name)::text, t.display_name::text, m.content_sha256::text,
           m.content_sha256 IS NOT NULL AND m.content_sha256 = governance.generated_document_digest(m.template_type, m.title, m.patient_id, m.facility_id, m.issued_date, m.verification_code, m.content_data)
      FROM m
      JOIN platform.tenants t ON t.tenant_id = m.tenant_id
      LEFT JOIN platform.facilities f ON f.tenant_id = m.tenant_id AND f.facility_id = m.facility_id
     WHERE (SELECT count(*) FROM m) = 1;
    PERFORM set_config('opes.verify_code', '', true);
END
$$;
REVOKE ALL ON FUNCTION governance.verify_generated_document(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION governance.verify_generated_document(text) TO opes_app;
