-- Pass 11a (module 6 Clinician Workspace & Task Inbox, D505). Fields and value sets from the TypeScript ClinicianInboxTask (wave2SeedData.ts);
-- sign = port of signClinicianInboxTaskRecord (status/signer/time) with the signer taken from the verified token. No escalation rule or threshold.
CREATE TABLE outpatient_clinical.clinician_inbox_task (
    tenant_id          varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120)  NOT NULL,
    facility_id        varchar(64),
    task_code          varchar(64),
    task_type          varchar(20)   NOT NULL CHECK (task_type IN ('result_sign_off', 'resident_cosign', 'verbal_order', 'shift_handoff')),
    priority           varchar(10)   NOT NULL CHECK (priority IN ('critical', 'high', 'routine')),
    patient_id         varchar(120)  NOT NULL,
    assigned_clinician varchar(120)  NOT NULL CHECK (btrim(assigned_clinician) <> ''),
    summary_en         varchar(1000) NOT NULL CHECK (btrim(summary_en) <> ''),
    summary_fr         varchar(1000) NOT NULL CHECK (btrim(summary_fr) <> ''),
    status             varchar(10)   NOT NULL CHECK (status IN ('pending', 'signed', 'escalated')),
    signed_by          varchar(120),
    signed_at          timestamptz,
    created_by         varchar(120)  NOT NULL,
    created_at         timestamptz   NOT NULL,
    updated_at         timestamptz   NOT NULL,
    version            bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK ((status = 'signed') = (signed_by IS NOT NULL AND signed_at IS NOT NULL))
);
CREATE UNIQUE INDEX clinician_inbox_task_code_uq ON outpatient_clinical.clinician_inbox_task (tenant_id, task_code) WHERE task_code IS NOT NULL;
CREATE INDEX clinician_inbox_task_page_idx ON outpatient_clinical.clinician_inbox_task (tenant_id, created_at DESC, id DESC);
CREATE INDEX clinician_inbox_task_assignee_idx ON outpatient_clinical.clinician_inbox_task (tenant_id, assigned_clinician, status, created_at DESC);

SELECT platform.enable_tenant_rls('outpatient_clinical.clinician_inbox_task');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.clinician_inbox_task TO opes_app;   -- never deleted
