-- Closed-loop results (audit C-12). Flag api.mobile_practitioner (default OFF). Synthetic data only in tests.
-- 1) Who may acknowledge: the ordering clinician (diagnostics.lab_order.requested_by_actor), or an ACTIVE covering clinician or delegate the ordering
--    clinician (or an admin) recorded here. Rows are ended, never deleted or rewritten.
CREATE TABLE outpatient_clinical.result_cover (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    principal    varchar(120) NOT NULL CHECK (btrim(principal) <> ''),
    cover_actor  varchar(120) NOT NULL CHECK (btrim(cover_actor) <> ''),
    kind         varchar(10)  NOT NULL CHECK (kind IN ('covering', 'delegate')),
    valid_from   timestamptz  NOT NULL,
    valid_to     timestamptz,
    created_by   varchar(120) NOT NULL,
    created_at   timestamptz  NOT NULL,
    ended_by     varchar(120),
    ended_at     timestamptz,
    version      bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK (principal <> cover_actor),
    CHECK (valid_to IS NULL OR valid_to > valid_from),
    CHECK ((ended_by IS NULL) = (ended_at IS NULL))
);
CREATE INDEX result_cover_principal_idx ON outpatient_clinical.result_cover (tenant_id, principal, valid_from DESC);
CREATE INDEX result_cover_actor_idx ON outpatient_clinical.result_cover (tenant_id, cover_actor, valid_from DESC);
CREATE INDEX result_cover_page_idx ON outpatient_clinical.result_cover (tenant_id, created_at DESC, id DESC);
SELECT platform.enable_tenant_rls('outpatient_clinical.result_cover');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.result_cover TO opes_app;   -- update only ends a row

-- 2) Escalation of unacknowledged critical results: the clinic sets the interval and the next-level recipient. NO default interval is shipped
--    (clinical policy, verification required): without a row nothing escalates and the API says not_configured.
CREATE TABLE outpatient_clinical.result_escalation_setting (
    tenant_id             varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    critical_ack_minutes  integer      NOT NULL CHECK (critical_ack_minutes BETWEEN 1 AND 10080),
    escalate_to_actor     varchar(120) NOT NULL CHECK (btrim(escalate_to_actor) <> ''),
    active                boolean      NOT NULL,
    updated_by            varchar(120) NOT NULL,
    updated_at            timestamptz  NOT NULL,
    version               bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id)
);
SELECT platform.enable_tenant_rls('outpatient_clinical.result_escalation_setting');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.result_escalation_setting TO opes_app;

-- 3) Routing/escalation log: level 0 = routed to covering clinicians/delegates at release, level 1 = escalated after the configured interval.
--    One row per (order version, level, recipient): the job is replay-safe. Append-only.
CREATE TABLE outpatient_clinical.result_routing (
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    lab_order_id   varchar(120) NOT NULL,
    order_version  bigint       NOT NULL CHECK (order_version >= 1),
    level          integer      NOT NULL CHECK (level IN (0, 1)),
    recipient      varchar(120) NOT NULL,
    facility_id    varchar(64),
    routed_at      timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, lab_order_id, order_version, level, recipient)
);
CREATE INDEX result_routing_time_idx ON outpatient_clinical.result_routing (tenant_id, routed_at DESC);
SELECT platform.enable_tenant_rls('outpatient_clinical.result_routing');
GRANT SELECT, INSERT ON outpatient_clinical.result_routing TO opes_app;

-- 4) The acknowledgement records in what capacity the clinician acknowledged.
ALTER TABLE outpatient_clinical.result_acknowledgement ADD COLUMN acting_as varchar(10) CHECK (acting_as IN ('ordering', 'covering', 'delegate'));
