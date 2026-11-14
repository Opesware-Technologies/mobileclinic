-- Pass 3F-1: typed versioned forms (immutable versions + hash-sealed submissions), terminology concepts, workflow-rule registry and change requests
-- (expand step; JSON scaffold table from V15000 untouched). Source: TypeScript VersionedFormTemplate/FormSubmissionRecord/TerminologyConcept/WorkflowRuleRecord/
-- ChangeRequestRecord (types/index.ts:1625-1746), offlineSqlEngine.ts:6090-6325 and wave1Engine.ts:224-335.

CREATE TABLE governance.form_template (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id               varchar(120) NOT NULL,
    form_code        varchar(80)  NOT NULL CHECK (btrim(form_code) <> ''),
    current_version  integer      NOT NULL CHECK (current_version >= 1),
    status           varchar(10)  NOT NULL CHECK (status IN ('draft', 'published', 'archived')),
    created_by_actor varchar(120) NOT NULL,
    created_at       timestamptz  NOT NULL,
    version          bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE UNIQUE INDEX form_code_uq ON governance.form_template (tenant_id, form_code);

-- every version is kept forever: TypeScript overwrote the form in place, so the structure a past submission was filled against was lost
CREATE TABLE governance.form_template_version (
    tenant_id        varchar(64)  NOT NULL,
    form_id          varchar(120) NOT NULL,
    version          integer      NOT NULL CHECK (version >= 1),
    version_label    varchar(20)  NOT NULL,
    blueprint_section varchar(120) NOT NULL,
    module_number    integer      NOT NULL,
    title_en         varchar(300) NOT NULL,
    title_fr         varchar(300) NOT NULL,
    fields           jsonb        NOT NULL CHECK (jsonb_typeof(fields) = 'array'),
    changelog_note   text         NOT NULL,
    updated_by_actor varchar(120) NOT NULL,
    updated_at       timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, form_id, version),
    FOREIGN KEY (tenant_id, form_id) REFERENCES governance.form_template (tenant_id, id)
);

CREATE TABLE governance.form_submission (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    form_id            varchar(120) NOT NULL,
    form_code          varchar(80)  NOT NULL,
    form_title         varchar(300) NOT NULL,
    locked_version     integer      NOT NULL,
    locked_version_label varchar(20) NOT NULL,
    patient_id         varchar(120) NOT NULL,
    patient_name       varchar(200) NOT NULL,
    submitted_by_actor varchar(120) NOT NULL,
    submitted_at       timestamptz  NOT NULL,
    values_json        jsonb        NOT NULL,
    verification_hash  varchar(80)  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, form_id, locked_version) REFERENCES governance.form_template_version (tenant_id, form_id, version)
);
CREATE INDEX form_submission_patient_idx ON governance.form_submission (tenant_id, patient_id, submitted_at DESC);

CREATE TABLE governance.terminology_concept (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id               varchar(120) NOT NULL,
    domain           varchar(15)  NOT NULL CHECK (domain IN ('diagnosis', 'laboratory', 'medication', 'procedure')),
    primary_code     varchar(80)  NOT NULL CHECK (btrim(primary_code) <> ''),
    primary_system   varchar(15)  NOT NULL CHECK (primary_system IN ('ICD-10', 'ICD-11', 'SNOMED-CT', 'LOINC', 'ATC', 'CENAME-EML')),
    display_en       varchar(400) NOT NULL,
    display_fr       varchar(400) NOT NULL,
    minsante_category varchar(200) NOT NULL,
    status           varchar(12)  NOT NULL CHECK (status IN ('active', 'deprecated')),
    mappings         jsonb        NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(mappings) = 'array'),
    created_by_actor varchar(120) NOT NULL,
    created_at       timestamptz  NOT NULL,
    version          bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE UNIQUE INDEX terminology_code_uq ON governance.terminology_concept (tenant_id, primary_system, primary_code);

CREATE TABLE governance.workflow_rule (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id               varchar(120) NOT NULL,
    rule_code        varchar(80)  NOT NULL CHECK (btrim(rule_code) <> ''),
    name_en          varchar(400) NOT NULL,
    name_fr          varchar(400) NOT NULL,
    module_number    integer      NOT NULL,
    trigger_event    varchar(80)  NOT NULL,
    condition_expression text     NOT NULL,
    action_type      varchar(80)  NOT NULL,
    action_target    varchar(300) NOT NULL,
    is_enabled       boolean      NOT NULL,
    last_triggered_at timestamptz,
    trigger_count    bigint       NOT NULL DEFAULT 0 CHECK (trigger_count >= 0),
    created_by_actor varchar(120) NOT NULL,
    created_at       timestamptz  NOT NULL,
    version          bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE UNIQUE INDEX workflow_rule_code_uq ON governance.workflow_rule (tenant_id, rule_code);

CREATE TABLE governance.change_request (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id               varchar(120) NOT NULL,
    cr_number        varchar(40)  NOT NULL,
    title            varchar(400) NOT NULL CHECK (btrim(title) <> ''),
    wave_or_phase    varchar(120) NOT NULL,
    modules_affected jsonb        NOT NULL CHECK (jsonb_typeof(modules_affected) = 'array'),
    additive_only_verified boolean NOT NULL,
    backup_snapshot_id varchar(200),
    feature_flag_key varchar(200),
    pilot_tenant_id  varchar(64),
    rollback_plan    text         NOT NULL CHECK (btrim(rollback_plan) <> ''),
    status           varchar(20)  NOT NULL CHECK (status IN ('draft', 'pending_approval', 'approved_deployed', 'rolled_back')),
    requested_by_actor varchar(120) NOT NULL,
    approved_by_actor varchar(120),
    deployed_at      timestamptz,
    created_at       timestamptz  NOT NULL,
    version          bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT cr_deployed_consistent CHECK ((status IN ('approved_deployed', 'rolled_back')) = (approved_by_actor IS NOT NULL AND deployed_at IS NOT NULL)),
    CONSTRAINT cr_separation_of_duties CHECK (approved_by_actor IS NULL OR approved_by_actor <> requested_by_actor)
);
CREATE UNIQUE INDEX cr_number_uq ON governance.change_request (tenant_id, cr_number);

SELECT platform.enable_tenant_rls('governance.form_template');
SELECT platform.enable_tenant_rls('governance.form_template_version');
SELECT platform.enable_tenant_rls('governance.form_submission');
SELECT platform.enable_tenant_rls('governance.terminology_concept');
SELECT platform.enable_tenant_rls('governance.workflow_rule');
SELECT platform.enable_tenant_rls('governance.change_request');
GRANT SELECT, INSERT, UPDATE ON governance.form_template TO opes_app;           -- only current_version/status change
GRANT SELECT, INSERT ON governance.form_template_version TO opes_app;           -- versions are immutable
GRANT SELECT, INSERT ON governance.form_submission TO opes_app;                 -- submissions are sealed with a hash and never edited
GRANT SELECT, INSERT ON governance.terminology_concept TO opes_app;
GRANT SELECT, INSERT, UPDATE ON governance.workflow_rule TO opes_app;           -- enable/disable
GRANT SELECT, INSERT, UPDATE ON governance.change_request TO opes_app;          -- status transitions

-- atomic numbering for change requests (TypeScript used list length + 1 and a hard-coded year)
CREATE TABLE governance.cr_counter (
    tenant_id  varchar(64) NOT NULL REFERENCES platform.tenants (tenant_id),
    name       varchar(30) NOT NULL,
    year       integer     NOT NULL,
    next_value bigint      NOT NULL CHECK (next_value >= 0),
    PRIMARY KEY (tenant_id, name, year)
);
SELECT platform.enable_tenant_rls('governance.cr_counter');
GRANT SELECT, INSERT, UPDATE ON governance.cr_counter TO opes_app;
