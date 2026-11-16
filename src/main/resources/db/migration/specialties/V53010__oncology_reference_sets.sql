-- Module 28 Oncology: clinic-imported reference data and the records that use it. NOTHING clinical is shipped: the TNM stage-grouping rules and the CTCAE term catalogue
-- (with each term's defined grades) are imported by the clinic together with the classification system / edition they come from (AJCC or UICC TNM edition; CTCAE version).
-- Imports are insert-only and versioned (a new import of the same kind/site/system becomes active, the earlier one stays inactive). A staging or adverse-event record snapshots
-- the edition it was made under, so it is never re-interpreted when a newer edition is imported.
CREATE TABLE specialties.oncology_reference_set (
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id             varchar(120) NOT NULL,
    kind           varchar(20)  NOT NULL CHECK (kind IN ('tnm_grouping', 'ctcae_catalogue')),
    site_code      varchar(40)  CHECK (site_code ~ '^[A-Za-z0-9][A-Za-z0-9_.-]{0,39}$'),     -- the clinic's own key for the cancer site / staging chapter
    staging_system varchar(8)   CHECK (staging_system IN ('AJCC', 'UICC')),
    edition        varchar(40)  NOT NULL CHECK (btrim(edition) <> ''),
    source         varchar(300) NOT NULL CHECK (btrim(source) <> ''),
    row_count      integer      NOT NULL CHECK (row_count > 0),
    active         boolean      NOT NULL DEFAULT true,
    imported_by    varchar(120) NOT NULL,
    imported_at    timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    CHECK ((kind = 'tnm_grouping') = (site_code IS NOT NULL AND staging_system IS NOT NULL))
);
CREATE UNIQUE INDEX oncology_reference_set_active_uq ON specialties.oncology_reference_set (tenant_id, kind, coalesce(site_code, ''), coalesce(staging_system, '')) WHERE active;
CREATE INDEX oncology_reference_set_page_idx ON specialties.oncology_reference_set (tenant_id, imported_at DESC, id DESC);

-- stage-grouping rows: T, N, M tokens exactly as the imported table spells them; '*' matches any value (the most specific matching row wins)
CREATE TABLE specialties.oncology_tnm_rule (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    set_id      varchar(120) NOT NULL,
    seq         integer      NOT NULL,
    t           varchar(12)  NOT NULL,
    n           varchar(12)  NOT NULL,
    m           varchar(12)  NOT NULL,
    stage_group varchar(40)  NOT NULL CHECK (btrim(stage_group) <> ''),
    PRIMARY KEY (tenant_id, set_id, seq),
    FOREIGN KEY (tenant_id, set_id) REFERENCES specialties.oncology_reference_set (tenant_id, id)
);

-- CTCAE terms: code, name, system organ class and the grades the imported term defines (comma separated, each 1-5)
CREATE TABLE specialties.oncology_ctcae_term (
    tenant_id varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    set_id    varchar(120) NOT NULL,
    code      varchar(40)  NOT NULL,
    name      varchar(300) NOT NULL CHECK (btrim(name) <> ''),
    soc       varchar(200),
    grades    varchar(20)  NOT NULL CHECK (grades ~ '^[1-5](,[1-5]){0,4}$'),
    PRIMARY KEY (tenant_id, set_id, code),
    FOREIGN KEY (tenant_id, set_id) REFERENCES specialties.oncology_reference_set (tenant_id, id)
);

-- a patient's TNM staging (immutable: a correction is a new record); the edition and the grouping that produced the stage are recorded with it
CREATE TABLE specialties.oncology_staging (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id              varchar(120) NOT NULL,
    facility_id     varchar(64)  NOT NULL,
    patient_id      varchar(120) NOT NULL,
    reference_set_id varchar(120) NOT NULL,
    staging_system  varchar(8)   NOT NULL CHECK (staging_system IN ('AJCC', 'UICC')),
    edition         varchar(40)  NOT NULL,
    site_code       varchar(40)  NOT NULL,
    basis           varchar(12)  NOT NULL CHECK (basis IN ('clinical', 'pathological')),
    t               varchar(12)  NOT NULL,
    n               varchar(12)  NOT NULL,
    m               varchar(12)  NOT NULL,
    stage_group     varchar(40)  NOT NULL,
    icdo_topography varchar(10),
    icdo_morphology varchar(12),
    staged_on       date         NOT NULL,
    note            varchar(2000),
    recorded_by     varchar(120) NOT NULL,
    created_at      timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, reference_set_id) REFERENCES specialties.oncology_reference_set (tenant_id, id)
);
CREATE INDEX oncology_staging_page_idx ON specialties.oncology_staging (tenant_id, facility_id, created_at DESC, id DESC);
CREATE INDEX oncology_staging_patient_idx ON specialties.oncology_staging (tenant_id, patient_id, created_at DESC, id DESC);

-- a CTCAE adverse event (immutable); the grade was checked against the grades the imported term defines
CREATE TABLE specialties.oncology_adverse_event (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id               varchar(120) NOT NULL,
    facility_id      varchar(64)  NOT NULL,
    patient_id       varchar(120) NOT NULL,
    reference_set_id varchar(120) NOT NULL,
    edition          varchar(40)  NOT NULL,
    term_code        varchar(40)  NOT NULL,
    term_name        varchar(300) NOT NULL,
    grade            smallint     NOT NULL CHECK (grade BETWEEN 1 AND 5),
    onset_date       date         NOT NULL,
    note             varchar(2000),
    recorded_by      varchar(120) NOT NULL,
    created_at       timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, reference_set_id) REFERENCES specialties.oncology_reference_set (tenant_id, id)
);
CREATE INDEX oncology_adverse_event_page_idx ON specialties.oncology_adverse_event (tenant_id, facility_id, created_at DESC, id DESC);
CREATE INDEX oncology_adverse_event_patient_idx ON specialties.oncology_adverse_event (tenant_id, patient_id, created_at DESC, id DESC);

SELECT platform.enable_tenant_rls('specialties.oncology_reference_set');
SELECT platform.enable_tenant_rls('specialties.oncology_tnm_rule');
SELECT platform.enable_tenant_rls('specialties.oncology_ctcae_term');
SELECT platform.enable_tenant_rls('specialties.oncology_staging');
SELECT platform.enable_tenant_rls('specialties.oncology_adverse_event');
GRANT SELECT, INSERT, UPDATE ON specialties.oncology_reference_set TO opes_app;      -- only 'active' is ever updated; never deleted
GRANT SELECT, INSERT ON specialties.oncology_tnm_rule TO opes_app;                   -- append-only
GRANT SELECT, INSERT ON specialties.oncology_ctcae_term TO opes_app;                 -- append-only
GRANT SELECT, INSERT ON specialties.oncology_staging TO opes_app;                    -- immutable
GRANT SELECT, INSERT ON specialties.oncology_adverse_event TO opes_app;              -- immutable
