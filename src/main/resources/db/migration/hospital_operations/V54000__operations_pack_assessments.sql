-- D5400: standards-based typed depth for modules 60-69, 72, 73, 75 (existing module keys and flags; no new module).
-- An assessment is the output of a published rule applied to typed inputs and to the clinic's own parameters; the parameters used are stored with it. Reviewed, never deleted.

CREATE TABLE hospital_operations.ops_pack_rule_config (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    module      varchar(40)  NOT NULL CHECK (module ~ '^[a-z][a-z0-9_]{0,39}$'),
    rule_code   varchar(80)  NOT NULL CHECK (rule_code ~ '^[a-z][a-z0-9_]{0,79}$'),
    params      jsonb        NOT NULL CHECK (jsonb_typeof(params) = 'object'),
    updated_by  varchar(120) NOT NULL,
    updated_at  timestamptz  NOT NULL,
    version     bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, module, rule_code)
);

CREATE TABLE hospital_operations.ops_pack_assessment (
    tenant_id     varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120)  NOT NULL,
    facility_id   varchar(64)   NOT NULL,
    module        varchar(40)   NOT NULL CHECK (module ~ '^[a-z][a-z0-9_]{0,39}$'),
    rule_code     varchar(80)   NOT NULL CHECK (rule_code ~ '^[a-z][a-z0-9_]{0,79}$'),
    subject_ref   varchar(200),
    inputs        jsonb         NOT NULL CHECK (jsonb_typeof(inputs) = 'object'),
    params_used   jsonb         NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(params_used) = 'object'),
    score         numeric(14,3),
    band          varchar(80)   NOT NULL,
    flags         jsonb         NOT NULL DEFAULT '[]'::jsonb,
    details       jsonb         NOT NULL DEFAULT '{}'::jsonb,
    rule_edition  varchar(160)  NOT NULL,
    status        varchar(12)   NOT NULL CHECK (status IN ('recorded', 'reviewed')),
    recorded_by   varchar(120)  NOT NULL,
    recorded_at   timestamptz   NOT NULL,
    reviewed_by   varchar(120),
    reviewed_at   timestamptz,
    review_note   varchar(2000),
    updated_at    timestamptz   NOT NULL,
    version       bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK ((status = 'reviewed') = (reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL))
);
CREATE INDEX ops_pack_assessment_page_idx ON hospital_operations.ops_pack_assessment (tenant_id, facility_id, recorded_at DESC, id DESC);
CREATE INDEX ops_pack_assessment_module_idx ON hospital_operations.ops_pack_assessment (tenant_id, module, recorded_at DESC, id DESC);

SELECT platform.enable_tenant_rls('hospital_operations.ops_pack_rule_config');
SELECT platform.enable_tenant_rls('hospital_operations.ops_pack_assessment');
GRANT SELECT, INSERT, UPDATE ON hospital_operations.ops_pack_rule_config TO opes_app;     -- versioned, never deleted
GRANT SELECT, INSERT, UPDATE ON hospital_operations.ops_pack_assessment TO opes_app;      -- reviewed, never deleted
