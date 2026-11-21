-- Server drafts for "Continue on another device" (flag api.mobile_practitioner). One row per (kind, id): the structured form JSON of an encounter or
-- treatment that has NOT been recorded yet (a recorded encounter is insert-only and final), plus the current form step and the 60 s editing lease.
-- For a progress note the S/O/A/P text stays in outpatient_clinical.progress_note (its version is the ETag); this row only holds step + lease.
-- Owned by one user (the same person on phone and PC); never shared. Tenant RLS forced; no DELETE grant: a draft ends as submitted or discarded.
CREATE TABLE outpatient_clinical.clinical_draft (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    kind              varchar(20)  NOT NULL CHECK (kind IN ('encounter', 'treatment', 'progress_note')),
    id                varchar(120) NOT NULL,
    facility_id       varchar(64),
    patient_id        varchar(120) NOT NULL,
    owner_actor       varchar(120) NOT NULL,
    step              varchar(60)  CHECK (step IS NULL OR step ~ '^[a-z0-9_-]{1,60}$'),
    form              jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(form) = 'object' AND octet_length(form::text) <= 65536),
    status            varchar(10)  NOT NULL DEFAULT 'open' CHECK (status IN ('open', 'submitted', 'discarded')),
    lease_link_id     uuid,
    lease_device      varchar(5)   CHECK (lease_device IS NULL OR lease_device IN ('pc', 'phone')),
    lease_label       varchar(160),
    lease_expires_at  timestamptz,
    created_at        timestamptz  NOT NULL,
    updated_at        timestamptz  NOT NULL,
    version           bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, kind, id),
    CONSTRAINT clinical_draft_lease_complete CHECK ((lease_link_id IS NULL) = (lease_expires_at IS NULL) AND (lease_link_id IS NULL) = (lease_device IS NULL))
);
CREATE INDEX clinical_draft_patient_idx ON outpatient_clinical.clinical_draft (tenant_id, patient_id, created_at DESC, id DESC);
CREATE INDEX clinical_draft_owner_idx ON outpatient_clinical.clinical_draft (tenant_id, owner_actor, created_at DESC, id DESC);
SELECT platform.enable_tenant_rls('outpatient_clinical.clinical_draft');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.clinical_draft TO opes_app;
