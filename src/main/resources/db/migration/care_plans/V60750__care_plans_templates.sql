-- Care plans (module care_plans, flag api.care_plans default OFF). Templates are a tenant-wide library; every clinical check, target and cadence is tenant
-- configuration. Nothing clinical is seeded: targets are optional and every check carries "verification required" until a clinician with admin rights verifies
-- the version (D3). A version is immutable once created; edits create a new version. Publishing requires the current version to be verified.
CREATE SCHEMA IF NOT EXISTS care_plans;
GRANT USAGE ON SCHEMA care_plans TO opes_app;

CREATE TABLE care_plans.template (
    tenant_id          varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120)  NOT NULL,
    code               varchar(60)   NOT NULL CHECK (code ~ '^[A-Za-z0-9_.-]{1,60}$'),
    name_en            varchar(200)  NOT NULL CHECK (btrim(name_en) <> ''),
    name_fr            varchar(200)  NOT NULL CHECK (btrim(name_fr) <> ''),
    condition_tag      varchar(20)   NOT NULL CHECK (condition_tag IN ('diabetes', 'hypertension', 'hiv', 'antenatal', 'asthma', 'ckd', 'tb', 'other')),
    visibility         varchar(30)   NOT NULL CHECK (visibility IN ('staff_only', 'patient_subscribable')),
    status             varchar(12)   NOT NULL DEFAULT 'draft' CHECK (status IN ('draft', 'published', 'retired')),
    current_version_no integer       NOT NULL DEFAULT 1 CHECK (current_version_no >= 1),
    published_version_no integer,
    published_by       varchar(120),
    published_at       timestamptz,
    created_by         varchar(120)  NOT NULL,
    created_at         timestamptz   NOT NULL DEFAULT now(),
    updated_at         timestamptz   NOT NULL DEFAULT now(),
    version            bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT template_published_ck CHECK ((status = 'draft') = (published_version_no IS NULL) OR status = 'retired')
);
CREATE UNIQUE INDEX template_code_uq ON care_plans.template (tenant_id, code);
CREATE INDEX template_list_idx ON care_plans.template (tenant_id, created_at DESC, id DESC);

-- definition: {cadence:{kind: weekly|every_n_days|monthly_day, value:int}, durationMonths:int|null, monthlyReview:bool, refillEveryDays:int|null,
--              education:[{titleEn,titleFr,bodyEn,bodyFr}], allowPatientChat:bool}
-- checks:     [{code,labelEn,labelFr,kind: numeric|coded|boolean|free_text, unit, source: vitals|lab|manual, targetLow, targetHigh, targetNote}]
CREATE TABLE care_plans.template_version (
    tenant_id           varchar(64)   NOT NULL,
    template_id         varchar(120)  NOT NULL,
    version_no          integer       NOT NULL CHECK (version_no >= 1),
    definition          jsonb         NOT NULL,
    checks              jsonb         NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(checks) = 'array'),
    verification_status varchar(12)   NOT NULL DEFAULT 'unverified' CHECK (verification_status IN ('unverified', 'verified')),
    verified_by         varchar(120),
    verified_at         timestamptz,
    verification_note   varchar(1000),
    created_by          varchar(120)  NOT NULL,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, template_id, version_no),
    FOREIGN KEY (tenant_id, template_id) REFERENCES care_plans.template (tenant_id, id),
    CONSTRAINT template_version_verified_ck CHECK ((verification_status = 'verified') = (verified_by IS NOT NULL AND verified_at IS NOT NULL))
);
CREATE INDEX template_version_time_idx ON care_plans.template_version (tenant_id, created_at DESC);

SELECT platform.enable_tenant_rls('care_plans.template');
SELECT platform.enable_tenant_rls('care_plans.template_version');
GRANT SELECT, INSERT, UPDATE ON care_plans.template TO opes_app;
GRANT SELECT, INSERT ON care_plans.template_version TO opes_app;
GRANT UPDATE (verification_status, verified_by, verified_at, verification_note) ON care_plans.template_version TO opes_app;
