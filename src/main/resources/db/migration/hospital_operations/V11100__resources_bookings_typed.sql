-- Pass 3G-1: typed hospital resources (rooms, equipment, vehicles) and bookings (expand step; JSON scaffold tables from V11000 untouched; inventory-items stays generic).
-- Source: TypeScript HospitalResource/ResourceBooking (types/index.ts:271-291), bookResource (offlineSqlEngine.ts:3209). TypeScript accepted any times (end before start) and double-booked freely.

CREATE TABLE hospital_operations.resource (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    facility_id varchar(64),
    name        varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    category    varchar(10)  NOT NULL CHECK (category IN ('room', 'equipment', 'vehicle')),
    description text         NOT NULL DEFAULT '',
    status      varchar(15)  NOT NULL CHECK (status IN ('available', 'maintenance', 'out_of_service')),
    location    varchar(200) NOT NULL DEFAULT '',
    created_by_actor varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL,
    version     bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE UNIQUE INDEX resource_name_uq ON hospital_operations.resource (tenant_id, COALESCE(facility_id, ''), lower(name));

CREATE TABLE hospital_operations.booking (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    facility_id varchar(64),
    resource_id varchar(120) NOT NULL,
    purpose     varchar(500) NOT NULL CHECK (btrim(purpose) <> ''),
    patient_id  varchar(120),
    start_time  timestamptz  NOT NULL,
    end_time    timestamptz  NOT NULL,
    booked_by_actor varchar(120) NOT NULL,
    status      varchar(10)  NOT NULL CHECK (status IN ('confirmed', 'pending', 'cancelled')),
    cancel_reason varchar(500),
    created_at  timestamptz  NOT NULL,
    version     bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, resource_id) REFERENCES hospital_operations.resource (tenant_id, id),
    CONSTRAINT booking_time_order CHECK (end_time > start_time),
    CONSTRAINT booking_cancel_consistent CHECK ((status = 'cancelled') = (cancel_reason IS NOT NULL))
);
CREATE INDEX booking_resource_idx ON hospital_operations.booking (tenant_id, resource_id, start_time);
CREATE INDEX booking_patient_idx ON hospital_operations.booking (tenant_id, patient_id, start_time DESC);

SELECT platform.enable_tenant_rls('hospital_operations.resource');
SELECT platform.enable_tenant_rls('hospital_operations.booking');
GRANT SELECT, INSERT, UPDATE ON hospital_operations.resource TO opes_app;
GRANT SELECT, INSERT, UPDATE ON hospital_operations.booking TO opes_app;       -- only status/cancel reason change
