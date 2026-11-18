-- Module 79 Health Information Management: chart tracking and retention schedules.
-- Basis (verification required, from memory): ISO 15489-1:2016 (records management: retention, disposition, tracking). Rules are 'pending' in docs/CERTIFICATION_REGISTER.md.
-- NO retention period is built in: the statutory period differs by country and record class, so retention rules are clinic CONFIGURATION (versioned, audited) and ship EMPTY.
CREATE TABLE governance.him_retention_rule (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    record_class    varchar(40)  NOT NULL CHECK (record_class ~ '^[a-z][a-z0-9_]{0,39}$'),
    label_en        varchar(120) NOT NULL CHECK (btrim(label_en) <> ''),
    label_fr        varchar(120) NOT NULL CHECK (btrim(label_fr) <> ''),
    retention_years integer      NOT NULL CHECK (retention_years BETWEEN 1 AND 200),
    authority_ref   varchar(300) NOT NULL CHECK (btrim(authority_ref) <> ''),   -- the law or policy that sets the period, typed by the clinic
    active          boolean      NOT NULL DEFAULT true,
    updated_by      varchar(120) NOT NULL,
    updated_at      timestamptz  NOT NULL,
    version         bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, record_class)
);
CREATE TABLE governance.him_retention_rule_history (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    record_class    varchar(40)  NOT NULL,
    version         bigint       NOT NULL,
    retention_years integer      NOT NULL,
    authority_ref   varchar(300) NOT NULL,
    active          boolean      NOT NULL,
    changed_by      varchar(120) NOT NULL,
    changed_at      timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, record_class, version)
);

CREATE TABLE governance.him_chart (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id              varchar(120) NOT NULL,
    facility_id     varchar(64)  NOT NULL,
    patient_id      varchar(120) NOT NULL,
    record_class    varchar(40)  NOT NULL,
    closed_on       date         NOT NULL,
    retention_due   date         NOT NULL,                  -- closed_on + the configured years at registration
    rule_version    bigint       NOT NULL,                  -- the configuration version used
    location        varchar(200) NOT NULL CHECK (btrim(location) <> ''),
    status          varchar(12)  NOT NULL CHECK (status IN ('filed', 'checked_out', 'destroyed')),
    destroyed_at    timestamptz,
    destroyed_by    varchar(120),
    authorised_by   varchar(120),
    certificate_ref varchar(120),
    created_by      varchar(120) NOT NULL,
    created_at      timestamptz  NOT NULL,
    updated_at      timestamptz  NOT NULL,
    version         bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, record_class) REFERENCES governance.him_retention_rule (tenant_id, record_class),
    CHECK ((status = 'destroyed') = (destroyed_at IS NOT NULL AND destroyed_by IS NOT NULL AND authorised_by IS NOT NULL AND certificate_ref IS NOT NULL)),
    CHECK (retention_due >= closed_on)
);
CREATE INDEX him_chart_page_idx ON governance.him_chart (tenant_id, facility_id, created_at DESC, id DESC);
CREATE INDEX him_chart_due_idx ON governance.him_chart (tenant_id, facility_id, retention_due) WHERE status = 'filed';
CREATE INDEX him_chart_patient_idx ON governance.him_chart (tenant_id, patient_id, created_at DESC);

-- insert-only movement log
CREATE TABLE governance.him_chart_movement (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    chart_id    varchar(120) NOT NULL,
    movement    varchar(8)   NOT NULL CHECK (movement IN ('out', 'in')),
    party       varchar(200) NOT NULL CHECK (btrim(party) <> ''),     -- borrower on 'out', receiving location on 'in'
    reason      varchar(500),
    moved_by    varchar(120) NOT NULL,
    moved_at    timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, chart_id) REFERENCES governance.him_chart (tenant_id, id)
);
CREATE INDEX him_chart_movement_idx ON governance.him_chart_movement (tenant_id, chart_id, moved_at, id);

SELECT platform.enable_tenant_rls('governance.him_retention_rule');
SELECT platform.enable_tenant_rls('governance.him_retention_rule_history');
SELECT platform.enable_tenant_rls('governance.him_chart');
SELECT platform.enable_tenant_rls('governance.him_chart_movement');
GRANT SELECT, INSERT, UPDATE ON governance.him_retention_rule TO opes_app;      -- deactivated, never deleted
GRANT SELECT, INSERT ON governance.him_retention_rule_history TO opes_app;      -- append-only
GRANT SELECT, INSERT, UPDATE ON governance.him_chart TO opes_app;               -- destroyed rows stay as the disposition record
GRANT SELECT, INSERT ON governance.him_chart_movement TO opes_app;              -- append-only
