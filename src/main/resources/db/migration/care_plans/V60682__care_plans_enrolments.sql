-- Enrolments ("their day" rule, care team) and the rolling visit plan. Each visit is booked through outpatient_clinical scheduling (its slot, overbooking and
-- visit-type rules apply); the unique (enrolment, seq) makes the generator idempotent. registry_ref points at an existing register record (NCD/HIV/pregnancy/TB)
-- by reference only; nothing is copied.
CREATE TABLE care_plans.enrolment (
    tenant_id            varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id                   varchar(120)  NOT NULL,
    facility_id          varchar(64)   NOT NULL,
    patient_id           varchar(120)  NOT NULL,
    template_id          varchar(120)  NOT NULL,
    template_version_no  integer       NOT NULL,
    offering_id          varchar(120)  NOT NULL,
    origin               varchar(20)   NOT NULL CHECK (origin IN ('clinician', 'self_subscribe')),
    status               varchar(20)   NOT NULL CHECK (status IN ('pending_acceptance', 'pending_payment', 'active', 'paused', 'completed', 'withdrawn', 'discharged', 'declined')),
    primary_clinician_id varchar(120),
    care_team            text[]        NOT NULL DEFAULT '{}',
    day_rule             jsonb,
    start_date           date,
    end_date             date,
    registry_kind        varchar(20)   CHECK (registry_kind IS NULL OR registry_kind IN ('ncd', 'hiv', 'pregnancy', 'tb')),
    registry_ref         varchar(120),
    next_visit_at        timestamptz,
    last_visit_at        timestamptz,
    missed_count         integer       NOT NULL DEFAULT 0,
    seq_base             integer       NOT NULL DEFAULT 0 CHECK (seq_base >= 0),   -- a new day rule restarts numbering after the last visit
    accepted_by          varchar(120),
    accepted_at          timestamptz,
    status_reason        varchar(500),
    created_by           varchar(120)  NOT NULL,
    created_at           timestamptz   NOT NULL DEFAULT now(),
    updated_at           timestamptz   NOT NULL DEFAULT now(),
    version              bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, template_id, template_version_no) REFERENCES care_plans.template_version (tenant_id, template_id, version_no),
    FOREIGN KEY (tenant_id, offering_id) REFERENCES care_plans.offering (tenant_id, id),
    CONSTRAINT enrolment_registry_ck CHECK ((registry_kind IS NULL) = (registry_ref IS NULL)),
    CONSTRAINT enrolment_active_ck CHECK (status NOT IN ('active', 'paused') OR (primary_clinician_id IS NOT NULL AND day_rule IS NOT NULL AND start_date IS NOT NULL))
);
CREATE INDEX enrolment_list_idx ON care_plans.enrolment (tenant_id, facility_id, status, created_at DESC, id DESC);
CREATE INDEX enrolment_patient_idx ON care_plans.enrolment (tenant_id, patient_id, created_at DESC);
CREATE INDEX enrolment_clinician_idx ON care_plans.enrolment (tenant_id, primary_clinician_id, status, next_visit_at);
CREATE INDEX enrolment_team_idx ON care_plans.enrolment USING gin (care_team);
CREATE UNIQUE INDEX enrolment_open_uq ON care_plans.enrolment (tenant_id, patient_id, template_id, facility_id)
    WHERE status IN ('pending_acceptance', 'pending_payment', 'active', 'paused');

CREATE TABLE care_plans.enrolment_visit (
    tenant_id        varchar(64)   NOT NULL,
    id               varchar(120)  NOT NULL,
    enrolment_id     varchar(120)  NOT NULL,
    facility_id      varchar(64)   NOT NULL,
    seq              integer       NOT NULL CHECK (seq >= 1),
    planned_at       timestamptz   NOT NULL,
    appointment_id   varchar(120),
    status           varchar(12)   NOT NULL CHECK (status IN ('planned', 'booked', 'attended', 'missed', 'excused', 'cancelled')),
    booking_error    varchar(300),
    cancel_pending   boolean       NOT NULL DEFAULT false,   -- the scheduling appointment still has to be cancelled (patient unsubscribed)
    missed_at        timestamptz,
    escalation_step  integer       NOT NULL DEFAULT 0,
    follow_up_id     varchar(120),
    created_at       timestamptz   NOT NULL DEFAULT now(),
    updated_at       timestamptz   NOT NULL DEFAULT now(),
    version          bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, enrolment_id) REFERENCES care_plans.enrolment (tenant_id, id)
);
CREATE UNIQUE INDEX enrolment_visit_seq_uq ON care_plans.enrolment_visit (tenant_id, enrolment_id, seq);
CREATE INDEX enrolment_visit_due_idx ON care_plans.enrolment_visit (tenant_id, status, planned_at);
CREATE INDEX enrolment_visit_time_idx ON care_plans.enrolment_visit (tenant_id, created_at DESC, id DESC);

SELECT platform.enable_tenant_rls('care_plans.enrolment');
SELECT platform.enable_tenant_rls('care_plans.enrolment_visit');
GRANT SELECT, INSERT, UPDATE ON care_plans.enrolment TO opes_app;
GRANT SELECT, INSERT, UPDATE ON care_plans.enrolment_visit TO opes_app;
