-- Pass 3A-1a: typed patient aggregate (expand step). The JSON scaffold table patient_access.patients (V2000)
-- stays untouched until the migrate + contract steps. Source: TypeScript `Patient` (src/types/index.ts:36).
-- Every table: tenant_id + facility_id, RLS ENABLED+FORCED with USING and WITH CHECK (platform.enable_tenant_rls).

CREATE TABLE patient_access.patient (
    tenant_id           varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                  varchar(120) NOT NULL,
    facility_id         varchar(64),                       -- registering site; NULL = organisation-wide
    clinic_number       varchar(40)  NOT NULL,             -- display number, unique per tenant+facility
    national_health_id  varchar(64),                       -- Cameroon INS (MINSANTE)
    full_name           varchar(200) NOT NULL CHECK (btrim(full_name) <> ''),
    age_years           smallint     NOT NULL CHECK (age_years BETWEEN 0 AND 150),
    gender              varchar(10)  NOT NULL CHECK (gender IN ('male', 'female', 'other')),
    phone               varchar(40)  NOT NULL,
    village             varchar(120) NOT NULL,
    region              varchar(80),
    health_district     varchar(120),
    latitude            numeric(9, 6) CHECK (latitude BETWEEN -90 AND 90),
    longitude           numeric(9, 6) CHECK (longitude BETWEEN -180 AND 180),
    emergency_contact   varchar(200),
    preferred_language  varchar(10) CHECK (preferred_language IN ('en', 'fr', 'es', 'pidgin', 'fulfulde')),
    registered_at       timestamptz  NOT NULL DEFAULT now(),
    archived_at         timestamptz,                       -- soft delete: EMR records are never hard-deleted
    archived_by         varchar(120),
    archive_reason      varchar(500),
    version             bigint       NOT NULL DEFAULT 1,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT patient_archive_complete CHECK ((archived_at IS NULL) = (archived_by IS NULL)),
    CONSTRAINT patient_coordinates_both_or_none CHECK ((latitude IS NULL) = (longitude IS NULL))
);
CREATE UNIQUE INDEX patient_clinic_number_uq ON patient_access.patient (tenant_id, COALESCE(facility_id, ''), clinic_number);
CREATE INDEX patient_facility_idx ON patient_access.patient (tenant_id, facility_id);
CREATE INDEX patient_phone_idx ON patient_access.patient (tenant_id, phone);
CREATE INDEX patient_national_id_idx ON patient_access.patient (tenant_id, national_health_id) WHERE national_health_id IS NOT NULL;

CREATE TABLE patient_access.patient_allergy (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    patient_id  varchar(120) NOT NULL,
    position    smallint     NOT NULL CHECK (position >= 0),
    facility_id varchar(64),
    allergy     varchar(200) NOT NULL CHECK (btrim(allergy) <> ''),
    PRIMARY KEY (tenant_id, patient_id, position),
    FOREIGN KEY (tenant_id, patient_id) REFERENCES patient_access.patient (tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE patient_access.patient_chronic_condition (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    patient_id  varchar(120) NOT NULL,
    position    smallint     NOT NULL CHECK (position >= 0),
    facility_id varchar(64),
    condition   varchar(200) NOT NULL CHECK (btrim(condition) <> ''),
    PRIMARY KEY (tenant_id, patient_id, position),
    FOREIGN KEY (tenant_id, patient_id) REFERENCES patient_access.patient (tenant_id, id) ON DELETE CASCADE
);

-- Atomic per-tenant+facility counters (replaces the TypeScript `patients.length + 85` numbering, BR-004).
CREATE TABLE patient_access.facility_counter (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id  varchar(64)  NOT NULL DEFAULT '',        -- '' = organisation-wide
    counter_name varchar(40)  NOT NULL,
    next_value   bigint       NOT NULL CHECK (next_value >= 0),
    PRIMARY KEY (tenant_id, facility_id, counter_name)
);

SELECT platform.enable_tenant_rls('patient_access.patient');
SELECT platform.enable_tenant_rls('patient_access.patient_allergy');
SELECT platform.enable_tenant_rls('patient_access.patient_chronic_condition');
SELECT platform.enable_tenant_rls('patient_access.facility_counter');
GRANT SELECT, INSERT, UPDATE ON patient_access.patient TO opes_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON patient_access.patient_allergy TO opes_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON patient_access.patient_chronic_condition TO opes_app;
GRANT SELECT, INSERT, UPDATE ON patient_access.facility_counter TO opes_app;
