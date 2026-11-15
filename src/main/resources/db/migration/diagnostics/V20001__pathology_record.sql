-- Pass 11a (module 13 Anatomic Pathology & Cytology, D501). Generic form-register table (D500): typed common columns, form body in a shape-checked jsonb object.
-- The blueprint lists form names only (no fields); stages are copied verbatim from blueprint Part 13. No clinical rule, value or threshold.
CREATE TABLE diagnostics.pathology_record (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    patient_id         varchar(120),
    form_type          varchar(80)  NOT NULL CHECK (form_type IN ('histopathology_cytology_biopsy_requisition', 'microscopic_pathology_report', 'grossing_worksheet', 'block_slide_archive_log', 'frozen_section_report')),
    form_version       varchar(64),
    stage              varchar(40)  NOT NULL CHECK (stage IN ('specimen_received', 'grossing', 'blocks_and_slides', 'microscopy', 'report_signed', 'archived')),
    answers            jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(answers) = 'object'),
    notes              text         CHECK (length(notes) <= 8000),
    signatories        jsonb        NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(signatories) = 'array'),
    signed_by_actor    varchar(120),
    signed_at          timestamptz,
    withdrawn_by_actor varchar(120),
    withdrawn_at       timestamptz,
    created_by_actor   varchar(120) NOT NULL,
    created_at         timestamptz  NOT NULL,
    updated_at         timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK (patient_id IS NOT NULL),
    CHECK ((signed_by_actor IS NULL) = (signed_at IS NULL)),
    CHECK ((withdrawn_by_actor IS NULL) = (withdrawn_at IS NULL)),
    CHECK (withdrawn_at IS NULL OR signed_at IS NOT NULL)
);
CREATE INDEX pathology_record_page_idx ON diagnostics.pathology_record (tenant_id, created_at DESC, id DESC);
CREATE INDEX pathology_record_patient_idx ON diagnostics.pathology_record (tenant_id, patient_id, created_at DESC);

SELECT platform.enable_tenant_rls('diagnostics.pathology_record');
GRANT SELECT, INSERT, UPDATE ON diagnostics.pathology_record TO opes_app;   -- clinical records are never deleted
