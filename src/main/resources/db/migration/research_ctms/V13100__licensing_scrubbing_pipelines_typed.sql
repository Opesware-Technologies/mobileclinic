-- Pass 4A (D46-D48): typed data-licensing agreements, append-only scrubbing log, de-identification pipeline configuration (expand step; V13000 tables kept).
-- Sources: FacilityDataLicensingAgreement (types/index.ts:987), licensing methods (offlineSqlEngine.ts:4791-5050), ScrubbingAuditLogEntry + recordScrubbingLog (types/index.ts:1413, offlineSqlEngine.ts:5778),
-- DeidentificationPipelineConfig + save/deleteDeidentificationPipeline (types/index.ts:1270, offlineSqlEngine.ts:5542-5578). Money is whole XAF (bigint).
-- NOT converted (D49): export-jobs (payload generation lives in the TypeScript export engine, which is not ported); pipeline execution; the built-in pipeline presets (they hard-code salts in source).

CREATE TABLE research_ctms.sequence_counter (
    tenant_id  varchar(64) NOT NULL REFERENCES platform.tenants (tenant_id),
    name       varchar(40) NOT NULL,
    scope      varchar(20) NOT NULL,
    next_value bigint      NOT NULL CHECK (next_value >= 0),
    PRIMARY KEY (tenant_id, name, scope)
);
SELECT platform.enable_tenant_rls('research_ctms.sequence_counter');
GRANT SELECT, INSERT, UPDATE ON research_ctms.sequence_counter TO opes_app;

-- ---- licensing agreements: the V13000 table (consent_status drives cross-facility research eligibility) is extended, not replaced ----------------------------------
UPDATE research_ctms.licensing_agreements SET consent_status = 'pending_signature' WHERE consent_status = 'pending';
ALTER TABLE research_ctms.licensing_agreements ALTER COLUMN consent_status SET DEFAULT 'pending_signature';
ALTER TABLE research_ctms.licensing_agreements ADD CONSTRAINT licensing_status_vocab CHECK (consent_status IN ('active', 'pending_signature', 'suspended'));
ALTER TABLE research_ctms.licensing_agreements
    ADD COLUMN id                         varchar(120),
    ADD COLUMN facility_name              varchar(200),
    ADD COLUMN facility_code              varchar(60),
    ADD COLUMN license_type               varchar(80)  CHECK (license_type IN ('Academic & Clinical Research License', 'Public Health & Epidemiological Surveillance License', 'Commercial Life Sciences & AI Training License',
                                                                               'Enterprise Research & Public Health License', 'Academic Non-Profit Grant', 'Restricted Surveillance Only')),
    ADD COLUMN purposes_allowed           jsonb        CHECK (jsonb_typeof(purposes_allowed) = 'array'),
    ADD COLUMN compliance_standard        varchar(40)  CHECK (compliance_standard IN ('HIPAA_SAFE_HARBOR', 'AU_DATA_CONVENTION_MINSANTE', 'GDPR_HEALTH_COMPLIANT')),
    ADD COLUMN enforce_safe_harbor        boolean      NOT NULL DEFAULT true,
    ADD COLUMN prohibit_reidentification  boolean      NOT NULL DEFAULT true,
    ADD COLUMN compensation_model         varchar(30)  CHECK (compensation_model IN ('cash_xaf', 'medication_shipment', 'hospital_beds', 'diagnostic_equipment', 'hybrid_split')),
    ADD COLUMN cash_per_hundred_records_xaf bigint     CHECK (cash_per_hundred_records_xaf > 0),
    ADD COLUMN hybrid_cash_percentage     integer      CHECK (hybrid_cash_percentage BETWEEN 0 AND 100),
    ADD COLUMN hybrid_in_kind_percentage  integer      CHECK (hybrid_in_kind_percentage BETWEEN 0 AND 100),
    ADD COLUMN preferred_partner_id       varchar(60),
    ADD COLUMN preferred_in_kind_category varchar(30)  CHECK (preferred_in_kind_category IN ('Medications', 'Beds & Furniture', 'Diagnostic Equipment')),
    ADD COLUMN total_records_contributed  bigint       NOT NULL DEFAULT 0 CHECK (total_records_contributed >= 0),
    ADD COLUMN accrual_remainder          integer      NOT NULL DEFAULT 0 CHECK (accrual_remainder BETWEEN 0 AND 99),   -- record*XAF units not yet worth a whole XAF (rate is per hundred records)
    ADD COLUMN accrued_balance_xaf        bigint       NOT NULL DEFAULT 0 CHECK (accrued_balance_xaf >= 0),
    ADD COLUMN total_cash_disbursed_xaf   bigint       NOT NULL DEFAULT 0 CHECK (total_cash_disbursed_xaf >= 0),
    ADD COLUMN total_in_kind_claimed_xaf  bigint       NOT NULL DEFAULT 0 CHECK (total_in_kind_claimed_xaf >= 0),
    ADD COLUMN signatory_director_name    varchar(200),
    ADD COLUMN signatory_title            varchar(200),
    ADD COLUMN signed_at                  timestamptz,
    ADD COLUMN legal_contract_hash        varchar(80),
    ADD COLUMN created_by_actor           varchar(120),
    ADD COLUMN created_at                 timestamptz,
    ADD COLUMN version                    bigint       NOT NULL DEFAULT 1;
ALTER TABLE research_ctms.licensing_agreements ADD CONSTRAINT licensing_id_uq UNIQUE (tenant_id, id);
-- LEGACY STRATEGY: rows written by V13000 have id IS NULL (the typed columns did not exist); they keep their consent_status untouched, so cross-facility eligibility is unchanged, and are invisible to the typed API until re-created through it.
-- an active agreement is a signed one, with a real contract seal (TypeScript fabricated a signed date and a placeholder hash on creation)
ALTER TABLE research_ctms.licensing_agreements ADD CONSTRAINT licensing_active_is_signed
    CHECK (id IS NULL OR consent_status <> 'active' OR (signatory_director_name IS NOT NULL AND signatory_title IS NOT NULL AND signed_at IS NOT NULL AND legal_contract_hash ~ '^SHA256:[0-9a-f]{64}$'));
ALTER TABLE research_ctms.licensing_agreements ADD CONSTRAINT licensing_hybrid_split_sums
    CHECK (compensation_model IS DISTINCT FROM 'hybrid_split' OR hybrid_cash_percentage + hybrid_in_kind_percentage = 100);

-- every balance movement and every in-kind order; insert-only so the money trail cannot be rewritten
CREATE TABLE research_ctms.licence_ledger (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id               varchar(120) NOT NULL,
    facility_id      varchar(64)  NOT NULL,
    agreement_id     varchar(120) NOT NULL,
    kind             varchar(20)  NOT NULL CHECK (kind IN ('accrual', 'cash_payout', 'in_kind_claim')),
    amount_xaf       bigint       NOT NULL CHECK (amount_xaf > 0 OR kind = 'accrual'),
    records          bigint       NOT NULL DEFAULT 0 CHECK (records >= 0),
    balance_after_xaf bigint      NOT NULL CHECK (balance_after_xaf >= 0),
    reference        varchar(60)  NOT NULL,
    payout_method    varchar(40),
    account_hint     varchar(20),                                  -- last 4 characters only; the full wallet/account number is never stored
    product_id       varchar(60),
    product_name     varchar(300),
    partner_name     varchar(200),
    quantity         integer      CHECK (quantity > 0),
    delivery_status  varchar(20)  CHECK (delivery_status IN ('pending_dispatch', 'in_transit', 'delivered')),
    estimated_arrival timestamptz,
    actor            varchar(120) NOT NULL,
    created_at       timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, facility_id) REFERENCES research_ctms.licensing_agreements (tenant_id, facility_id),
    CONSTRAINT ledger_cash_has_method CHECK (kind <> 'cash_payout' OR payout_method IS NOT NULL),
    CONSTRAINT ledger_in_kind_has_product CHECK (kind <> 'in_kind_claim' OR (product_id IS NOT NULL AND quantity IS NOT NULL AND delivery_status IS NOT NULL))
);
CREATE UNIQUE INDEX licence_ledger_reference_uq ON research_ctms.licence_ledger (tenant_id, reference);
CREATE INDEX licence_ledger_facility_idx ON research_ctms.licence_ledger (tenant_id, facility_id, created_at DESC);
SELECT platform.enable_tenant_rls('research_ctms.licence_ledger');
GRANT SELECT, INSERT ON research_ctms.licence_ledger TO opes_app;

-- ---- scrubbing log: non-sensitive export audit trail, insert-only ------------------------------------------------------------------------------------------------
CREATE TABLE research_ctms.scrubbing_log (
    tenant_id             varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    log_id                varchar(40)  NOT NULL,
    occurred_at           timestamptz  NOT NULL,
    operation_type        varchar(30)  NOT NULL CHECK (operation_type IN ('RESEARCH_EXPORT_DOWNLOAD', 'RESEARCH_EXPORT_CLIPBOARD', 'PHARMACY_DATASET_DOWNLOAD', 'BATCH_PIPELINE_DOWNLOAD')),
    selected_category     varchar(40)  NOT NULL CHECK (selected_category IN ('clinical_medicine_research', 'ai_machine_learning_training', 'drug_betterment_pharmacology', 'epidemiological_surveillance',
                                                                             'health_economics_supply_chain', 'pharmacy_safe_harbor', 'pharmacy_authorized_identified', 'batch_custom_pipeline')),
    category_label        varchar(200) NOT NULL CHECK (btrim(category_label) <> ''),
    output_format         varchar(10)  NOT NULL CHECK (output_format IN ('json', 'csv', 'sql', 'jsonl', 'fhir_json')),
    record_count          bigint       NOT NULL CHECK (record_count >= 0),
    pii_fields_scrubbed_count bigint   NOT NULL CHECK (pii_fields_scrubbed_count >= 0),
    compliance_standard   varchar(120) NOT NULL CHECK (btrim(compliance_standard) <> ''),
    rules_applied         jsonb        NOT NULL CHECK (jsonb_typeof(rules_applied) = 'array'),
    schema_validation_status varchar(15) NOT NULL CHECK (schema_validation_status IN ('VERIFIED', 'NOT_APPLICABLE')),
    certificate_digest_short varchar(64) NOT NULL,
    zero_phi_attested     boolean      NOT NULL,
    recorded_by_actor     varchar(120) NOT NULL,
    PRIMARY KEY (tenant_id, log_id)
);
CREATE INDEX scrubbing_log_time_idx ON research_ctms.scrubbing_log (tenant_id, occurred_at DESC, log_id DESC);
SELECT platform.enable_tenant_rls('research_ctms.scrubbing_log');
GRANT SELECT, INSERT ON research_ctms.scrubbing_log TO opes_app;

-- ---- de-identification pipeline configuration (execution is not part of this table) -----------------------------------------------------------------------------
CREATE TABLE research_ctms.deid_pipeline (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    name               varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    description        varchar(1000) NOT NULL DEFAULT '',
    preset_origin      varchar(30)  NOT NULL CHECK (preset_origin IN ('hipaa_safe_harbor', 'strict_ai_corpus', 'pharmacovigilance_regional', 'custom')),
    pseudonym_salt     varchar(128) NOT NULL CHECK (btrim(pseudonym_salt) <> ''),     -- secret: write-only through the API, never returned
    pseudonym_prefix   varchar(20)  NOT NULL CHECK (btrim(pseudonym_prefix) <> ''),
    age_strategy       varchar(30)  NOT NULL CHECK (age_strategy IN ('safe_harbor_5yr_90plus', 'decade_10yr_90plus', 'broad_lifecycle_strata', 'suppress_age')),
    temporal_strategy  varchar(30)  NOT NULL CHECK (temporal_strategy IN ('year_quarter_offset', 'year_only', 'epi_week', 'redact_all_dates')),
    geo_strategy       varchar(20)  NOT NULL CHECK (geo_strategy IN ('region_only', 'country_only', 'redact_all_geo')),
    standard_rules     jsonb        NOT NULL CHECK (jsonb_typeof(standard_rules) = 'object'),
    custom_rules       jsonb        NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(custom_rules) = 'array'),
    created_by_actor   varchar(120) NOT NULL,
    created_at         timestamptz  NOT NULL,
    updated_at         timestamptz  NOT NULL,
    retired_at         timestamptz,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
-- a name identifies one live pipeline per tenant (case-insensitive); a retired pipeline frees its name
CREATE UNIQUE INDEX deid_pipeline_name_uq ON research_ctms.deid_pipeline (tenant_id, lower(name)) WHERE retired_at IS NULL;
SELECT platform.enable_tenant_rls('research_ctms.deid_pipeline');
GRANT SELECT, INSERT, UPDATE ON research_ctms.deid_pipeline TO opes_app;      -- no DELETE: TypeScript hard-deleted custom pipelines; they are retired instead
