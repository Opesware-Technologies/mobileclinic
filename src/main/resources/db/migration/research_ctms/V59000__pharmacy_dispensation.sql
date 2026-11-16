-- Module 81 (D1610): the accepted pharmacy dispensation itself. V38210 only kept the idempotency key; the parsed dispensation was dropped.
-- Written in the SAME transaction as its pharmacy_ingest_key row. Stores what the FHIR parser produces for the dispensation: an opaque patient reference
-- (the FHIR Patient id, or a generated pseudonym), the medication / ATC code, quantity, facility and times. Direct identifiers the parser also reads
-- (name, birth date, phone, address, national id) are NOT persisted. Insert-only: no UPDATE / DELETE grant. No prices are invented (cost columns stay null unless configured).
CREATE TABLE research_ctms.pharmacy_dispensation (
    tenant_id         varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id                varchar(64)   NOT NULL,
    facility_id       varchar(64)   NOT NULL,
    external_key      varchar(300),
    patient_ref       varchar(128)  NOT NULL,
    medication_name   varchar(300)  NOT NULL,
    generic_name      varchar(300),
    atc_code          varchar(32)   NOT NULL,
    drug_category     varchar(32)   NOT NULL,
    formulation       varchar(64),
    dosage            varchar(300),
    frequency         varchar(64),
    duration_days     integer       NOT NULL CHECK (duration_days >= 0),
    quantity_dispensed numeric(14,3) NOT NULL CHECK (quantity_dispensed >= 0),
    unit              varchar(64),
    indication_icd10  varchar(32),
    unit_cost         numeric(14,2),
    total_cost        numeric(14,2),
    dispensed_at      timestamptz   NOT NULL,
    recorded_at       timestamptz   NOT NULL DEFAULT now(),
    recorded_by_actor varchar(128)  NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE UNIQUE INDEX pharmacy_dispensation_external_key_uq ON research_ctms.pharmacy_dispensation (tenant_id, external_key) WHERE external_key IS NOT NULL;
CREATE INDEX pharmacy_dispensation_time_idx ON research_ctms.pharmacy_dispensation (tenant_id, recorded_at DESC, id DESC);
CREATE INDEX pharmacy_dispensation_facility_idx ON research_ctms.pharmacy_dispensation (tenant_id, facility_id, dispensed_at DESC);
SELECT platform.enable_tenant_rls('research_ctms.pharmacy_dispensation');
GRANT SELECT, INSERT ON research_ctms.pharmacy_dispensation TO opes_app;
