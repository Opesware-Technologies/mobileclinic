-- Check results (values recorded against the template's configured checks; source of truth for vitals/labs stays in those modules, source_ref links to it),
-- refill tracking and the monthly review. Check results and refill collections are append-only facts.
CREATE TABLE care_plans.check_result (
    tenant_id     varchar(64)   NOT NULL,
    id            varchar(120)  NOT NULL,
    enrolment_id  varchar(120)  NOT NULL,
    visit_id      varchar(120),
    check_code    varchar(60)   NOT NULL,
    value_num     numeric(14,4),
    value_text    varchar(500),
    source        varchar(20)   NOT NULL CHECK (source IN ('manual', 'vitals', 'lab', 'patient_reported')),
    source_ref    varchar(200),
    recorded_by   varchar(120)  NOT NULL,
    recorded_at   timestamptz   NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, enrolment_id) REFERENCES care_plans.enrolment (tenant_id, id),
    CONSTRAINT check_result_value_ck CHECK (value_num IS NOT NULL OR value_text IS NOT NULL)
);
CREATE INDEX check_result_trend_idx ON care_plans.check_result (tenant_id, enrolment_id, check_code, recorded_at);

CREATE TABLE care_plans.refill_event (
    tenant_id     varchar(64)   NOT NULL,
    id            varchar(120)  NOT NULL,
    enrolment_id  varchar(120)  NOT NULL,
    due_date      date          NOT NULL,
    status        varchar(10)   NOT NULL CHECK (status IN ('due', 'collected', 'missed')),
    collected_at  timestamptz,
    dispense_ref  varchar(200),
    recorded_by   varchar(120),
    created_at    timestamptz   NOT NULL DEFAULT now(),
    version       bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, enrolment_id) REFERENCES care_plans.enrolment (tenant_id, id)
);
CREATE UNIQUE INDEX refill_event_due_uq ON care_plans.refill_event (tenant_id, enrolment_id, due_date);
CREATE INDEX refill_event_time_idx ON care_plans.refill_event (tenant_id, created_at DESC, id DESC);

CREATE TABLE care_plans.review (
    tenant_id     varchar(64)   NOT NULL,
    id            varchar(120)  NOT NULL,
    enrolment_id  varchar(120)  NOT NULL,
    facility_id   varchar(64)   NOT NULL,
    period        char(7)       NOT NULL CHECK (period ~ '^[0-9]{4}-[0-9]{2}$'),
    status        varchar(10)   NOT NULL CHECK (status IN ('due', 'signed')),
    summary       varchar(4000),
    decisions     varchar(4000),
    follow_up_id  varchar(120),
    signed_by     varchar(120),
    signed_at     timestamptz,
    created_at    timestamptz   NOT NULL DEFAULT now(),
    version       bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, enrolment_id) REFERENCES care_plans.enrolment (tenant_id, id),
    CONSTRAINT review_signed_ck CHECK ((status = 'signed') = (signed_by IS NOT NULL AND signed_at IS NOT NULL AND summary IS NOT NULL))
);
CREATE UNIQUE INDEX review_period_uq ON care_plans.review (tenant_id, enrolment_id, period);
CREATE INDEX review_due_idx ON care_plans.review (tenant_id, status, facility_id, created_at DESC, id DESC);

SELECT platform.enable_tenant_rls('care_plans.check_result');
SELECT platform.enable_tenant_rls('care_plans.refill_event');
SELECT platform.enable_tenant_rls('care_plans.review');
GRANT SELECT, INSERT ON care_plans.check_result TO opes_app;
GRANT SELECT, INSERT, UPDATE ON care_plans.refill_event TO opes_app;
GRANT SELECT, INSERT, UPDATE ON care_plans.review TO opes_app;
