-- Public-health standards registers (blueprint modules 42, 43, 45 + NCD register): disease surveillance (WHO IDSR 3rd ed.), malaria register (WHO Guidelines for malaria),
-- NCD register (WHO STEPS/PEN), immunisation (vaccination register + cold-chain log; the schedule is module 24 imported reference data). One typed record table, separated by module/kind; the standard-derived values
-- (week, classification, status) are stored as columns so the reports are index scans. A second table holds the per-tenant, versioned overrides of the published
-- catalogues (IDSR thresholds, NCD settings). Every table is forced-RLS and tenant-first indexed. See docs/CERTIFICATION_REGISTER.md.
CREATE TABLE public_health.phs_record (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id               varchar(120) NOT NULL,
    module           varchar(40)  NOT NULL CHECK (module IN ('disease_surveillance', 'malaria_register', 'ncd_register', 'immunisation_cold_chain')),
    kind             varchar(40)  NOT NULL CHECK (btrim(kind) <> ''),
    facility_id      varchar(64),
    subject_ref      varchar(120),
    parent_id        varchar(120),
    code             varchar(60)  NOT NULL CHECK (btrim(code) <> ''),
    event_date       date         NOT NULL,
    iso_year         integer      NOT NULL,
    iso_week         integer      NOT NULL CHECK (iso_week BETWEEN 1 AND 53),
    classification   varchar(60)  NOT NULL,
    status           varchar(40)  NOT NULL,
    data             jsonb        NOT NULL CHECK (jsonb_typeof(data) = 'object'),
    created_by_actor varchar(120) NOT NULL,
    created_at       timestamptz  NOT NULL,
    updated_at       timestamptz  NOT NULL,
    version          bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX phs_record_page_idx    ON public_health.phs_record (tenant_id, module, kind, created_at DESC, id DESC);
CREATE INDEX phs_record_code_idx    ON public_health.phs_record (tenant_id, module, kind, code, event_date);
CREATE INDEX phs_record_week_idx    ON public_health.phs_record (tenant_id, module, kind, iso_year, iso_week, code);
CREATE INDEX phs_record_date_idx    ON public_health.phs_record (tenant_id, module, kind, event_date);
CREATE INDEX phs_record_subject_idx ON public_health.phs_record (tenant_id, module, kind, subject_ref) WHERE subject_ref IS NOT NULL;
CREATE INDEX phs_record_parent_idx  ON public_health.phs_record (tenant_id, parent_id, event_date DESC) WHERE parent_id IS NOT NULL;

CREATE TABLE public_health.phs_config (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    module           varchar(40)  NOT NULL CHECK (module IN ('disease_surveillance', 'malaria_register', 'ncd_register', 'immunisation_cold_chain')),
    config_key       varchar(80)  NOT NULL CHECK (btrim(config_key) <> ''),
    value            jsonb        NOT NULL,
    updated_by_actor varchar(120) NOT NULL,
    updated_at       timestamptz  NOT NULL,
    version          bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, module, config_key)
);

SELECT platform.enable_tenant_rls('public_health.phs_record');
SELECT platform.enable_tenant_rls('public_health.phs_config');
GRANT SELECT, INSERT, UPDATE ON public_health.phs_record TO opes_app;
GRANT SELECT, INSERT, UPDATE ON public_health.phs_config TO opes_app;
