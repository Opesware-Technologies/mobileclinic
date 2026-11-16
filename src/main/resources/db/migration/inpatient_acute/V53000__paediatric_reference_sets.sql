-- Module 24 Paediatrics: clinic-imported reference data. NOTHING numeric is shipped: both tables are EMPTY until a clinic imports a published table
-- (WHO Child Growth Standards LMS tables; WHO EPI immunisation schedule) together with its source and version. Imports are insert-only and versioned;
-- a new import of the same kind/indicator/sex becomes the active set and the earlier one is kept (inactive) so a z-score can always be traced to its source.
CREATE TABLE inpatient_acute.paediatric_reference_set (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    kind         varchar(20)  NOT NULL CHECK (kind IN ('growth_lms', 'epi_schedule')),
    indicator    varchar(40)  CHECK (indicator IN ('weight_for_age', 'length_for_age', 'height_for_age', 'bmi_for_age', 'head_circumference_for_age')),
    sex          varchar(6)   CHECK (sex IN ('female', 'male')),
    age_unit     varchar(6)   CHECK (age_unit IN ('days', 'months')),
    tail_adjustment boolean   NOT NULL DEFAULT false,              -- apply the published restricted adjustment beyond +/-3 SD (set by the clinic from the table's own documentation)
    source       varchar(300) NOT NULL CHECK (btrim(source) <> ''),
    version_label varchar(60) NOT NULL CHECK (btrim(version_label) <> ''),
    row_count    integer      NOT NULL CHECK (row_count > 0),
    payload      jsonb        NOT NULL,                             -- the imported rows exactly as validated
    active       boolean      NOT NULL DEFAULT true,
    imported_by  varchar(120) NOT NULL,
    imported_at  timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    CHECK ((kind = 'growth_lms') = (indicator IS NOT NULL AND sex IS NOT NULL AND age_unit IS NOT NULL))
);
CREATE UNIQUE INDEX paediatric_reference_set_active_uq ON inpatient_acute.paediatric_reference_set (tenant_id, kind, coalesce(indicator, ''), coalesce(sex, '')) WHERE active;
CREATE INDEX paediatric_reference_set_page_idx ON inpatient_acute.paediatric_reference_set (tenant_id, imported_at DESC, id DESC);
SELECT platform.enable_tenant_rls('inpatient_acute.paediatric_reference_set');
GRANT SELECT, INSERT, UPDATE ON inpatient_acute.paediatric_reference_set TO opes_app;      -- only 'active' is ever updated; never deleted
