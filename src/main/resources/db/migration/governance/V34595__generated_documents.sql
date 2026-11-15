-- Slice 14 (D593): generated clinical documents (certificates, referrals, immunisation records ...), previously browser-only (engine state key
-- `generatedDocuments`). Source: TypeScript GeneratedDocument (src/types/index.ts) and save/get/deleteGeneratedDocument (src/db/offlineSqlEngine.ts).
-- DEVIATION (coordinator decision, D593): the TypeScript hard-deletes a document; here a document is VOIDED (voided_at / voided_by / void_reason) and kept,
-- so the record survives for retention and medico-legal review. There is no DELETE grant.
CREATE TABLE governance.generated_document (
    tenant_id          varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120)  NOT NULL,
    facility_id        varchar(64),
    template_type      varchar(40)   NOT NULL,
    title              varchar(300)  NOT NULL CHECK (btrim(title) <> ''),
    patient_id         varchar(120)  NOT NULL,
    patient_name       varchar(300)  NOT NULL,
    national_health_id varchar(80),
    facility_name      varchar(300)  NOT NULL CHECK (btrim(facility_name) <> ''),
    clinician_name     varchar(200)  NOT NULL CHECK (btrim(clinician_name) <> ''),
    min_sante_id       varchar(80),
    issued_date        varchar(40)   NOT NULL CHECK (btrim(issued_date) <> ''),
    content_data       jsonb         NOT NULL CHECK (jsonb_typeof(content_data) = 'object'),
    verification_code  varchar(60)   NOT NULL,
    created_at         timestamptz   NOT NULL,
    created_by         varchar(120)  NOT NULL,
    voided_at          timestamptz,
    voided_by          varchar(120),
    void_reason        varchar(500),
    version            bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT generated_document_verification_unique UNIQUE (tenant_id, verification_code),
    CONSTRAINT generated_document_void_consistent CHECK ((voided_at IS NULL) = (voided_by IS NULL) AND (voided_at IS NULL) = (void_reason IS NULL))
);
CREATE INDEX generated_document_page_idx ON governance.generated_document (tenant_id, created_at DESC, id DESC);
CREATE INDEX generated_document_patient_idx ON governance.generated_document (tenant_id, patient_id, created_at DESC, id DESC);
SELECT platform.enable_tenant_rls('governance.generated_document');
GRANT SELECT, INSERT, UPDATE ON governance.generated_document TO opes_app;   -- UPDATE = void only (by the service); never DELETE
