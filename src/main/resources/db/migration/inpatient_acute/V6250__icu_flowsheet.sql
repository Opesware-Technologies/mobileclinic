-- D420 (Pass 10B): critical-care flowsheet typed from the TypeScript IcuNicuFlowsheetRecord (src/db/wave2SeedData.ts:39; seed-only there, no engine method).
-- Append-only clinical documentation: opes_app gets SELECT, INSERT only. Scores and ventilator values are recorded as given: the TypeScript defines no
-- ranges, so the database enforces only the enumerations (docs/CLINICAL_REVIEW_TODO.md lists the range placeholder).
CREATE TABLE inpatient_acute.icu_flowsheet (
    tenant_id                 varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id                        varchar(120)  NOT NULL,
    facility_id               varchar(64),
    unit_type                 varchar(4)    NOT NULL CHECK (unit_type IN ('ICU', 'HDU', 'NICU')),
    bed_code                  varchar(60)   NOT NULL CHECK (btrim(bed_code) <> ''),
    patient_id                varchar(120)  NOT NULL,
    patient_name              varchar(200)  NOT NULL,
    sofa_score                integer       NOT NULL,
    apache_ii_score           integer       NOT NULL,
    rass_sedation_score       integer       NOT NULL,
    ventilator_mode           varchar(10)   NOT NULL CHECK (ventilator_mode IN ('SIMV', 'CPAP', 'HFNC', 'ROOM_AIR')),
    fio2_pct                  integer       NOT NULL,
    peep_cmh2o                numeric(6, 2) NOT NULL,
    nicu_phototherapy_active  boolean       NOT NULL DEFAULT false,
    kangaroo_mother_care      boolean       NOT NULL DEFAULT false,
    fluid_balance_ml_24h      integer       NOT NULL,
    recorded_by_actor         varchar(120)  NOT NULL,
    recorded_at               timestamptz   NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX icu_flowsheet_patient_idx ON inpatient_acute.icu_flowsheet (tenant_id, patient_id, recorded_at DESC);
CREATE INDEX icu_flowsheet_recorded_idx ON inpatient_acute.icu_flowsheet (tenant_id, recorded_at DESC, id DESC);
SELECT platform.enable_tenant_rls('inpatient_acute.icu_flowsheet');
GRANT SELECT, INSERT ON inpatient_acute.icu_flowsheet TO opes_app;
