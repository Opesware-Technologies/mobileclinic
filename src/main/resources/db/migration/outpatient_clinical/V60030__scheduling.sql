-- G1 module 2 Scheduling & Appointments (D1301-D1305). Visit-type catalogue is clinic authored (never seeded). Statuses are the blueprint workflow
-- (request -> confirm -> check-in, or no-show -> reschedule or cancel). No clinical content is stored.
CREATE TABLE outpatient_clinical.visit_type (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    code        varchar(40)  NOT NULL CHECK (btrim(code) <> ''),
    name_en     varchar(120) NOT NULL CHECK (btrim(name_en) <> ''),
    name_fr     varchar(120) NOT NULL CHECK (btrim(name_fr) <> ''),
    colour      varchar(9),
    default_minutes integer CHECK (default_minutes IS NULL OR default_minutes > 0),
    active      boolean      NOT NULL DEFAULT true,
    created_by  varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL,
    updated_at  timestamptz  NOT NULL,
    version     bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, code)
);
CREATE TABLE outpatient_clinical.appointment (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    facility_id   varchar(64)  NOT NULL,
    patient_id    varchar(120) NOT NULL,
    visit_type_code varchar(40) NOT NULL,
    provider_id   varchar(120),
    room_id       varchar(120),
    starts_at     timestamptz  NOT NULL,
    ends_at       timestamptz  NOT NULL,
    status        varchar(16)  NOT NULL CHECK (status IN ('requested', 'confirmed', 'checked_in', 'no_show', 'cancelled', 'rescheduled')),
    channel       varchar(16)  NOT NULL CHECK (channel IN ('desk', 'phone', 'portal')),
    series_id     varchar(120),
    rescheduled_to varchar(120),
    status_reason varchar(300),
    created_by    varchar(120) NOT NULL,
    created_at    timestamptz  NOT NULL,
    updated_at    timestamptz  NOT NULL,
    version       bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, visit_type_code) REFERENCES outpatient_clinical.visit_type (tenant_id, code),
    CHECK (ends_at > starts_at)
);
CREATE INDEX appointment_page_idx ON outpatient_clinical.appointment (tenant_id, starts_at DESC, id DESC);
CREATE INDEX appointment_provider_idx ON outpatient_clinical.appointment (tenant_id, provider_id, starts_at) WHERE provider_id IS NOT NULL;
CREATE INDEX appointment_room_idx ON outpatient_clinical.appointment (tenant_id, room_id, starts_at) WHERE room_id IS NOT NULL;
CREATE INDEX appointment_patient_idx ON outpatient_clinical.appointment (tenant_id, patient_id, starts_at DESC);
CREATE INDEX appointment_series_idx ON outpatient_clinical.appointment (tenant_id, series_id) WHERE series_id IS NOT NULL;
CREATE TABLE outpatient_clinical.appointment_waitlist (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    facility_id   varchar(64)  NOT NULL,
    patient_id    varchar(120) NOT NULL,
    visit_type_code varchar(40) NOT NULL,
    provider_id   varchar(120),
    earliest_at   timestamptz,
    latest_at     timestamptz,
    status        varchar(12)  NOT NULL CHECK (status IN ('waiting', 'booked', 'cancelled')),
    appointment_id varchar(120),
    created_by    varchar(120) NOT NULL,
    created_at    timestamptz  NOT NULL,
    updated_at    timestamptz  NOT NULL,
    version       bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, visit_type_code) REFERENCES outpatient_clinical.visit_type (tenant_id, code),
    CHECK ((status = 'booked') = (appointment_id IS NOT NULL))
);
CREATE INDEX appointment_waitlist_idx ON outpatient_clinical.appointment_waitlist (tenant_id, status, created_at, id);
SELECT platform.enable_tenant_rls('outpatient_clinical.visit_type');
SELECT platform.enable_tenant_rls('outpatient_clinical.appointment');
SELECT platform.enable_tenant_rls('outpatient_clinical.appointment_waitlist');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.visit_type, outpatient_clinical.appointment, outpatient_clinical.appointment_waitlist TO opes_app;   -- never deleted
