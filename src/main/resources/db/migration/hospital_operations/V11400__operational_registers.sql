-- D600: configurable operational registers for blueprint modules 64, 65, 66, 67, 68, 69, 72, 73 (one generic engine, module column).
-- The blueprint lists no form fields: record types (catalogue items) and their fields are clinic configuration, nothing is seeded.
-- Status vocabularies are the states of the blueprint flow table; an item's flow is an ordered subset (checked in the domain).

CREATE TABLE hospital_operations.register_record_type (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    module      varchar(30)  NOT NULL CHECK (module IN ('medical_waste', 'facility_preparedness', 'staff_learning', 'medical_education', 'patient_transport', 'ambulance_fleet', 'mortuary', 'visitor_security')),
    code        varchar(60)  NOT NULL CHECK (code ~ '^[a-z0-9][a-z0-9_-]*$'),
    name        varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    active      boolean      NOT NULL DEFAULT true,
    flow        jsonb        NOT NULL CHECK (jsonb_typeof(flow) = 'array' AND jsonb_array_length(flow) >= 1),
    fields      jsonb        NOT NULL DEFAULT '[]' CHECK (jsonb_typeof(fields) = 'array'),
    min_value   numeric,
    max_value   numeric,
    requires_release_check boolean NOT NULL DEFAULT false,
    created_by_actor varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL,
    updated_at  timestamptz  NOT NULL,
    version     bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT register_record_type_code_uq UNIQUE (tenant_id, module, code),
    CONSTRAINT register_record_type_range CHECK (min_value IS NULL OR max_value IS NULL OR min_value <= max_value)
);
CREATE INDEX register_record_type_page_idx ON hospital_operations.register_record_type (tenant_id, module, created_at DESC, id DESC);

CREATE TABLE hospital_operations.register_record (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    facility_id varchar(64),
    module      varchar(30)  NOT NULL,
    kind        varchar(60)  NOT NULL,
    status      varchar(30)  NOT NULL,
    title       varchar(300) NOT NULL CHECK (btrim(title) <> ''),
    subject_ref varchar(200),
    occurred_at timestamptz  NOT NULL,
    quantity    numeric,
    unit        varchar(30),
    payload     jsonb        NOT NULL DEFAULT '{}' CHECK (jsonb_typeof(payload) = 'object'),
    flagged     boolean      NOT NULL DEFAULT false,
    linked_record_id varchar(120),
    created_by_actor varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL,
    updated_at  timestamptz  NOT NULL,
    version     bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, module, kind) REFERENCES hospital_operations.register_record_type (tenant_id, module, code),
    CONSTRAINT register_record_quantity_unit CHECK (quantity IS NULL OR (unit IS NOT NULL AND btrim(unit) <> ''))
);
CREATE INDEX register_record_page_idx ON hospital_operations.register_record (tenant_id, module, occurred_at DESC, id DESC);
CREATE INDEX register_record_status_idx ON hospital_operations.register_record (tenant_id, module, status, occurred_at DESC, id DESC);
CREATE INDEX register_record_kind_idx ON hospital_operations.register_record (tenant_id, module, kind, occurred_at DESC, id DESC);

-- Status history: insert-only (who moved a record to which state, when).
CREATE TABLE hospital_operations.register_status_event (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    record_id   varchar(120) NOT NULL,
    module      varchar(30)  NOT NULL,
    from_status varchar(30),
    to_status   varchar(30)  NOT NULL,
    at          timestamptz  NOT NULL,
    actor       varchar(120) NOT NULL,
    note        varchar(500),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, record_id) REFERENCES hospital_operations.register_record (tenant_id, id)
);
CREATE INDEX register_status_event_record_idx ON hospital_operations.register_status_event (tenant_id, record_id, at, id);

SELECT platform.enable_tenant_rls('hospital_operations.register_record_type');
SELECT platform.enable_tenant_rls('hospital_operations.register_record');
SELECT platform.enable_tenant_rls('hospital_operations.register_status_event');
GRANT SELECT, INSERT, UPDATE ON hospital_operations.register_record_type TO opes_app;
GRANT SELECT, INSERT, UPDATE ON hospital_operations.register_record TO opes_app;
GRANT SELECT, INSERT ON hospital_operations.register_status_event TO opes_app;     -- history is never changed
