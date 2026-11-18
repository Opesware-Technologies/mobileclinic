-- W3 (D1051-D1061): laboratory release and corrections, clinic reference data, critical-result escalation, site-scoped identifiers, signed radiology reports.
-- Every table: tenant_id first, forced RLS. Nothing clinical is seeded: reference intervals, critical limits, signers and site codes start EMPTY.

-- Site code (D1056): the SITE in ACC-{SITE}-{YYYY}-{NNNNNN} and RAD-{SITE}-{YYYY}-{NNNNNN}. Clinic data; set once per facility, never invented.
CREATE TABLE diagnostics.site_code (
    tenant_id   varchar(64) NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id varchar(64) NOT NULL,
    code        varchar(8)  NOT NULL CHECK (code ~ '^[A-Z0-9]{2,8}$'),
    set_by      varchar(120) NOT NULL,
    set_at      timestamptz NOT NULL,
    PRIMARY KEY (tenant_id, facility_id)
);
CREATE UNIQUE INDEX site_code_uq ON diagnostics.site_code (tenant_id, code);

-- People allowed to release lab results or sign final imaging reports (D1052, D1059). Clinic data, empty by default.
CREATE TABLE diagnostics.authorised_signer (
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id             varchar(64)  NOT NULL,
    kind           varchar(20)  NOT NULL CHECK (kind IN ('lab_verifier', 'radiologist', 'responsible_doctor')),
    actor_id       varchar(120) NOT NULL CHECK (btrim(actor_id) <> ''),
    display_name   varchar(200) NOT NULL CHECK (btrim(display_name) <> ''),
    licence_number varchar(80),
    added_by       varchar(120) NOT NULL,
    added_at       timestamptz  NOT NULL,
    revoked_by     varchar(120),
    revoked_at     timestamptz,
    revoke_reason  varchar(500),
    version        bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK ((revoked_at IS NULL) = (revoked_by IS NULL))
);
CREATE UNIQUE INDEX authorised_signer_active_uq ON diagnostics.authorised_signer (tenant_id, kind, actor_id) WHERE revoked_at IS NULL;

-- Whether the person who entered a result may also release it (D1052). Absent row = separation REQUIRED.
CREATE TABLE diagnostics.lab_workflow_setting (
    tenant_id                  varchar(64) NOT NULL REFERENCES platform.tenants (tenant_id),
    require_separate_verifier  boolean     NOT NULL,
    updated_by                 varchar(120) NOT NULL,
    updated_at                 timestamptz NOT NULL,
    version                    bigint      NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id)
);

-- Per-test reference intervals, units, methods, age/sex applicability and critical limits (D1054). Clinic data; versioned by retire + create; no row is seeded.
CREATE TABLE diagnostics.lab_test_reference (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(64)  NOT NULL,
    test_name     varchar(200) NOT NULL CHECK (btrim(test_name) <> ''),
    parameter     varchar(200) NOT NULL CHECK (btrim(parameter) <> ''),
    unit          varchar(60)  NOT NULL,
    method        varchar(200),
    sex           varchar(10)  NOT NULL DEFAULT 'any' CHECK (sex IN ('any', 'female', 'male')),
    age_min_years integer      CHECK (age_min_years >= 0),
    age_max_years integer      CHECK (age_max_years >= 0),
    low_value     numeric,
    high_value    numeric,
    critical_low  numeric,
    critical_high numeric,
    created_by    varchar(120) NOT NULL,
    created_at    timestamptz  NOT NULL,
    retired_by    varchar(120),
    retired_at    timestamptz,
    retire_reason varchar(500),
    version       bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK (age_min_years IS NULL OR age_max_years IS NULL OR age_min_years <= age_max_years),
    CHECK (low_value IS NULL OR high_value IS NULL OR low_value <= high_value),
    CHECK (critical_low IS NULL OR critical_high IS NULL OR critical_low <= critical_high),
    CHECK ((retired_at IS NULL) = (retired_by IS NULL))
);
CREATE INDEX lab_test_reference_idx ON diagnostics.lab_test_reference (tenant_id, lower(test_name), lower(parameter));

-- Result versions (D1053): the first release is version 1 (kind original); a correction or addendum is a NEW signed version that never overwrites an earlier one.
CREATE TABLE diagnostics.lab_result_version (
    tenant_id        varchar(64)  NOT NULL,
    lab_order_id     varchar(120) NOT NULL,
    version_no       integer      NOT NULL CHECK (version_no >= 1),
    facility_id      varchar(64),
    kind             varchar(12)  NOT NULL CHECK (kind IN ('original', 'correction', 'addendum')),
    results          jsonb        NOT NULL,
    interpretation   text,
    reason           varchar(1000),
    has_critical     boolean      NOT NULL DEFAULT false,
    signed_by_actor  varchar(120) NOT NULL,
    signed_at        timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, lab_order_id, version_no),
    FOREIGN KEY (tenant_id, lab_order_id) REFERENCES diagnostics.lab_order (tenant_id, id),
    CHECK ((kind = 'original') = (version_no = 1)),
    CHECK (kind = 'original' OR btrim(coalesce(reason, '')) <> '')
);

-- Critical-result escalation (D1055): who was called, the read-back and when. An internal event alone never counts.
CREATE TABLE diagnostics.lab_critical_escalation (
    tenant_id           varchar(64)  NOT NULL,
    id                  varchar(64)  NOT NULL,
    lab_order_id        varchar(120) NOT NULL,
    facility_id         varchar(64),
    result_version_no   integer      NOT NULL CHECK (result_version_no >= 1),
    recorded_by_actor   varchar(120) NOT NULL,
    called_person_name  varchar(200) NOT NULL CHECK (btrim(called_person_name) <> ''),
    called_person_role  varchar(100) NOT NULL CHECK (btrim(called_person_role) <> ''),
    method              varchar(20)  NOT NULL CHECK (method IN ('telephone', 'in_person', 'secure_message')),
    called_at           timestamptz  NOT NULL,
    read_back_confirmed boolean      NOT NULL,
    note                varchar(1000),
    recorded_at         timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, lab_order_id) REFERENCES diagnostics.lab_order (tenant_id, id)
);
CREATE INDEX lab_critical_escalation_idx ON diagnostics.lab_critical_escalation (tenant_id, lab_order_id, recorded_at);

-- Site-scoped accession numbers (D1056). Existing ACC-YYYY-NNN numbers stay as they are and are marked legacy; a legacy number can never look like a new one.
ALTER TABLE diagnostics.lab_order ADD COLUMN accession_legacy boolean NOT NULL DEFAULT false;
UPDATE diagnostics.lab_order SET accession_legacy = true WHERE accession_number !~ '^ACC-[A-Z0-9]{2,8}-[0-9]{4}-[0-9]{6}$';
ALTER TABLE diagnostics.lab_order ADD CONSTRAINT lab_accession_legacy_shape CHECK (NOT accession_legacy OR accession_number !~ '^ACC-[A-Z0-9]{2,8}-[0-9]{4}-[0-9]{6}$');
CREATE UNIQUE INDEX lab_accession_site_uq ON diagnostics.lab_order (tenant_id, accession_number) WHERE NOT accession_legacy;

-- Radiology (D1058-D1060): signed final report, legacy-import with UNKNOWN completion time, site-scoped RAD numbers that cannot collide with imported ones.
ALTER TABLE diagnostics.radiology_study
    ADD COLUMN source         varchar(15) NOT NULL DEFAULT 'native' CHECK (source IN ('native', 'legacy-import')),
    ADD COLUMN legacy_source  text,
    ADD COLUMN number_legacy  boolean     NOT NULL DEFAULT false,
    ADD COLUMN signed_by_actor varchar(120),
    ADD COLUMN signer_kind    varchar(20),
    ADD COLUMN signed_at      timestamptz;
UPDATE diagnostics.radiology_study SET source = 'legacy-import', legacy_source = 'typescript-offline-app' WHERE ordered_by_actor = 'legacy-import';
UPDATE diagnostics.radiology_study SET number_legacy = true WHERE study_number !~ '^RAD-[A-Z0-9]{2,8}-[0-9]{4}-[0-9]{6}$';
-- the importer used the ORDER time as a stand-in completion time: that is not a proven time, so it becomes UNKNOWN (null)
UPDATE diagnostics.radiology_study SET completed_at = NULL WHERE source = 'legacy-import' AND status = 'completed' AND completed_at = ordered_at;
ALTER TABLE diagnostics.radiology_study DROP CONSTRAINT radiology_completed_consistent;
ALTER TABLE diagnostics.radiology_study ADD CONSTRAINT radiology_completed_consistent
    CHECK ((status = 'completed') = (completed_by_actor IS NOT NULL AND (completed_at IS NOT NULL OR source = 'legacy-import')));
ALTER TABLE diagnostics.radiology_study ADD CONSTRAINT radiology_signed_consistent
    CHECK ((signed_by_actor IS NULL) = (signed_at IS NULL) AND (signed_by_actor IS NULL) = (signer_kind IS NULL));
ALTER TABLE diagnostics.radiology_study ADD CONSTRAINT radiology_number_legacy_shape CHECK (NOT number_legacy OR study_number !~ '^RAD-[A-Z0-9]{2,8}-[0-9]{4}-[0-9]{6}$');
CREATE UNIQUE INDEX radiology_number_site_uq ON diagnostics.radiology_study (tenant_id, study_number) WHERE NOT number_legacy;

SELECT platform.enable_tenant_rls('diagnostics.site_code');
SELECT platform.enable_tenant_rls('diagnostics.authorised_signer');
SELECT platform.enable_tenant_rls('diagnostics.lab_workflow_setting');
SELECT platform.enable_tenant_rls('diagnostics.lab_test_reference');
SELECT platform.enable_tenant_rls('diagnostics.lab_result_version');
SELECT platform.enable_tenant_rls('diagnostics.lab_critical_escalation');
GRANT SELECT, INSERT ON diagnostics.site_code TO opes_app;                       -- set once, never changed (a number already issued keeps its code)
GRANT SELECT, INSERT, UPDATE ON diagnostics.authorised_signer TO opes_app;       -- revocation updates the row; nothing is deleted
GRANT SELECT, INSERT, UPDATE ON diagnostics.lab_workflow_setting TO opes_app;
GRANT SELECT, INSERT, UPDATE ON diagnostics.lab_test_reference TO opes_app;      -- retire only; the values never change
GRANT SELECT, INSERT ON diagnostics.lab_result_version TO opes_app;              -- append-only: an earlier value is never overwritten or deleted
GRANT SELECT, INSERT ON diagnostics.lab_critical_escalation TO opes_app;         -- append-only
