-- Slice 14 (D591): the tenant's facility account profile, previously browser-only (offline engine state key `facilityAccount`).
-- Source: TypeScript FacilityAccountProfile (src/types/index.ts) and getFacilityAccount/updateFacilityAccount (src/db/offlineSqlEngine.ts).
-- One row per tenant (the TypeScript holds exactly one profile). Vocabularies are the TypeScript unions. The TypeScript demo default
-- (DEFAULT_FACILITY_ACCOUNT, a fictitious hospital) is NOT seeded: until the tenant admin saves the profile, there is none.
CREATE TABLE hospital_operations.facility_account (
    tenant_id              varchar(64)   NOT NULL PRIMARY KEY REFERENCES platform.tenants (tenant_id),
    facility_name          varchar(300)  NOT NULL CHECK (btrim(facility_name) <> ''),
    legal_entity_name      varchar(300),
    min_sante_code         varchar(80),
    facility_category      varchar(40)   CHECK (facility_category IN ('District Hospital', 'Sub-Divisional Hospital (CMA)', 'Integrated Health Centre (CSI)', 'Mobile Outreach Van')),
    region                 varchar(120),
    health_district        varchar(120),
    physical_address       varchar(500),
    gps_lat                double precision CHECK (gps_lat BETWEEN -90 AND 90),
    gps_lng                double precision CHECK (gps_lng BETWEEN -180 AND 180),
    director_name          varchar(200),
    director_phone         varchar(40),
    emergency_hotline      varchar(40),
    operating_hours        varchar(200),
    total_bed_capacity     int           CHECK (total_bed_capacity >= 0),
    active_ambulances      int           CHECK (active_ambulances >= 0),
    license_number         varchar(120),
    license_valid_until    varchar(40),
    dhis2_org_unit_code    varchar(80),
    sync_interval_minutes  int           CHECK (sync_interval_minutes >= 0),
    currency               varchar(3)    NOT NULL DEFAULT 'XAF' CHECK (currency = 'XAF'),
    onboarding_status      varchar(24)   CHECK (onboarding_status IN ('completed', 'in_progress', 'pending_verification')),
    version                bigint        NOT NULL DEFAULT 1,
    updated_at             timestamptz   NOT NULL,
    updated_by             varchar(120)  NOT NULL,
    CONSTRAINT facility_account_gps_pair CHECK ((gps_lat IS NULL) = (gps_lng IS NULL))
);
SELECT platform.enable_tenant_rls('hospital_operations.facility_account');
GRANT SELECT, INSERT, UPDATE ON hospital_operations.facility_account TO opes_app;   -- never DELETE: the TypeScript only updates the profile
