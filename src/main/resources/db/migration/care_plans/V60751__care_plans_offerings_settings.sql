-- Facility offerings of a template: price optional (NULL = not charged), and the missed-visit grace / escalation steps are UNSET until the facility sets them
-- (D8/D14): an offering cannot be activated while they are unset. Settings are per facility, UNSET (NULL) until set; nothing is defaulted.
CREATE TABLE care_plans.offering (
    tenant_id          varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120)  NOT NULL,
    template_id        varchar(120)  NOT NULL,
    facility_id        varchar(64)   NOT NULL,
    price_xaf          bigint        CHECK (price_xaf IS NULL OR price_xaf >= 0),
    billing_period     varchar(12)   CHECK (billing_period IS NULL OR billing_period IN ('monthly', 'quarterly', 'programme')),
    visit_type_code    varchar(40),
    slot_minutes       integer       CHECK (slot_minutes IS NULL OR slot_minutes BETWEEN 5 AND 480),
    missed_grace_days  integer       CHECK (missed_grace_days IS NULL OR missed_grace_days BETWEEN 0 AND 60),
    escalation_steps   jsonb         CHECK (escalation_steps IS NULL OR jsonb_typeof(escalation_steps) = 'array'),
    capacity           integer       CHECK (capacity IS NULL OR capacity > 0),
    status             varchar(10)   NOT NULL DEFAULT 'draft' CHECK (status IN ('draft', 'active', 'inactive')),
    created_by         varchar(120)  NOT NULL,
    created_at         timestamptz   NOT NULL DEFAULT now(),
    updated_at         timestamptz   NOT NULL DEFAULT now(),
    version            bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, template_id) REFERENCES care_plans.template (tenant_id, id),
    CONSTRAINT offering_active_configured_ck CHECK (status <> 'active' OR (missed_grace_days IS NOT NULL AND escalation_steps IS NOT NULL AND visit_type_code IS NOT NULL))
);
CREATE UNIQUE INDEX offering_template_facility_uq ON care_plans.offering (tenant_id, template_id, facility_id);
CREATE INDEX offering_list_idx ON care_plans.offering (tenant_id, facility_id, created_at DESC, id DESC);

CREATE TABLE care_plans.setting (
    tenant_id   varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id varchar(64)   NOT NULL,
    key         varchar(60)   NOT NULL CHECK (key IN ('generation_horizon_weeks', 'chat_banner_en', 'chat_banner_fr', 'emergency_number', 'reply_time_en', 'reply_time_fr',
                                                     'renewal_reminder_days', 'chat_ack_counts_as_result_ack')),
    value       varchar(1000),
    updated_by  varchar(120)  NOT NULL,
    updated_at  timestamptz   NOT NULL DEFAULT now(),
    version     bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, facility_id, key)
);

SELECT platform.enable_tenant_rls('care_plans.offering');
SELECT platform.enable_tenant_rls('care_plans.setting');
GRANT SELECT, INSERT, UPDATE ON care_plans.offering TO opes_app;
GRANT SELECT, INSERT, UPDATE ON care_plans.setting TO opes_app;
