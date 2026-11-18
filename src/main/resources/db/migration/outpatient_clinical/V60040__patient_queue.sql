-- G1 module 3 Queue & Patient Flow (D1306-D1309). Service points are clinic authored (never seeded). Statuses and routing are the blueprint workflow
-- (check-in -> ticket -> queue per service point -> called -> served -> routed to next point -> exit; waits logged). No clinical content is stored.
CREATE TABLE outpatient_clinical.service_point (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    code        varchar(40)  NOT NULL CHECK (btrim(code) <> ''),
    name_en     varchar(120) NOT NULL CHECK (btrim(name_en) <> ''),
    name_fr     varchar(120) NOT NULL CHECK (btrim(name_fr) <> ''),
    active      boolean      NOT NULL DEFAULT true,
    created_by  varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL,
    updated_at  timestamptz  NOT NULL,
    version     bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, code)
);
CREATE TABLE outpatient_clinical.queue_counter (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id varchar(64)  NOT NULL,
    service_point_code varchar(40) NOT NULL,
    service_day date         NOT NULL,
    last_value  integer      NOT NULL,
    PRIMARY KEY (tenant_id, facility_id, service_point_code, service_day)
);
CREATE TABLE outpatient_clinical.queue_ticket (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    facility_id varchar(64)  NOT NULL,
    patient_id  varchar(120) NOT NULL,
    appointment_id varchar(120),
    token_label varchar(64)  NOT NULL,
    service_point_code varchar(40) NOT NULL,
    status      varchar(10)  NOT NULL CHECK (status IN ('waiting', 'called', 'served', 'exited')),
    checked_in_at timestamptz NOT NULL,
    exited_at   timestamptz,
    exit_reason varchar(300),
    created_by  varchar(120) NOT NULL,
    updated_at  timestamptz  NOT NULL,
    version     bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, service_point_code) REFERENCES outpatient_clinical.service_point (tenant_id, code),
    CHECK ((status = 'exited') = (exited_at IS NOT NULL))
);
CREATE INDEX queue_ticket_board_idx ON outpatient_clinical.queue_ticket (tenant_id, facility_id, service_point_code, status, checked_in_at, id);
CREATE INDEX queue_ticket_patient_idx ON outpatient_clinical.queue_ticket (tenant_id, patient_id, checked_in_at DESC);
CREATE INDEX queue_ticket_page_idx ON outpatient_clinical.queue_ticket (tenant_id, checked_in_at DESC, id DESC);
CREATE TABLE outpatient_clinical.queue_movement (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    ticket_id   varchar(120) NOT NULL,
    seq         integer      NOT NULL,
    service_point_code varchar(40) NOT NULL,
    entered_at  timestamptz  NOT NULL,
    called_at   timestamptz,
    served_at   timestamptz,
    left_at     timestamptz,
    PRIMARY KEY (tenant_id, ticket_id, seq),
    FOREIGN KEY (tenant_id, ticket_id) REFERENCES outpatient_clinical.queue_ticket (tenant_id, id)
);
SELECT platform.enable_tenant_rls('outpatient_clinical.service_point');
SELECT platform.enable_tenant_rls('outpatient_clinical.queue_counter');
SELECT platform.enable_tenant_rls('outpatient_clinical.queue_ticket');
SELECT platform.enable_tenant_rls('outpatient_clinical.queue_movement');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.service_point, outpatient_clinical.queue_counter, outpatient_clinical.queue_ticket, outpatient_clinical.queue_movement TO opes_app;   -- never deleted
