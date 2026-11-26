-- Alerting standard (wave 6): tenant emergency-code catalogue and catalogue-based broadcasts. NOTHING is seeded: there are no built-in code meanings.
-- Example codes live only in docs/ALERTING_STANDARD.md, disabled, marked "verification required - set per facility".
-- Broadcasts carry the facility and a free-text location only: no patient id, name or clinical text (CHECKed for size, enforced by the API shape).
CREATE TABLE hospital_operations.emergency_code (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id              varchar(120) NOT NULL,
    code            varchar(40)  NOT NULL CHECK (code ~ '^[A-Za-z0-9_-]{1,40}$'),
    label_en        varchar(120) NOT NULL CHECK (btrim(label_en) <> ''),
    label_fr        varchar(120) NOT NULL CHECK (btrim(label_fr) <> ''),
    colour_token    varchar(40)  NOT NULL CHECK (colour_token ~ '^[a-z][a-z0-9_.-]{0,39}$'),
    severity        varchar(10)  NOT NULL CHECK (severity IN ('emergency', 'urgent', 'important', 'routine')),
    audience_roles  text[]       NOT NULL CHECK (cardinality(audience_roles) BETWEEN 1 AND 20),
    trigger_roles   text[]       NOT NULL DEFAULT ARRAY['admin', 'clinician', 'triage_nurse'] CHECK (cardinality(trigger_roles) BETWEEN 1 AND 20),
    response_en     varchar(1000) NOT NULL DEFAULT '',
    response_fr     varchar(1000) NOT NULL DEFAULT '',
    enabled         boolean      NOT NULL DEFAULT false,
    created_by      varchar(120) NOT NULL,
    created_at      timestamptz  NOT NULL,
    updated_by      varchar(120) NOT NULL,
    updated_at      timestamptz  NOT NULL,
    version         bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE UNIQUE INDEX emergency_code_code_uq ON hospital_operations.emergency_code (tenant_id, lower(code));
CREATE INDEX emergency_code_page_idx ON hospital_operations.emergency_code (tenant_id, code, id);
CREATE INDEX emergency_code_time_idx ON hospital_operations.emergency_code (tenant_id, created_at DESC, id DESC);
SELECT platform.enable_tenant_rls('hospital_operations.emergency_code');
GRANT SELECT, INSERT, UPDATE ON hospital_operations.emergency_code TO opes_app;   -- disabled, never deleted (broadcasts reference it)

CREATE TABLE hospital_operations.emergency_code_broadcast (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id               varchar(120) NOT NULL,
    code_id          varchar(120) NOT NULL,
    code_version     bigint       NOT NULL,
    facility_id      varchar(64)  NOT NULL,
    location_text    varchar(200) NOT NULL CHECK (btrim(location_text) <> ''),
    severity         varchar(10)  NOT NULL CHECK (severity IN ('emergency', 'urgent', 'important', 'routine')),
    raised_by        varchar(120) NOT NULL,
    raised_at        timestamptz  NOT NULL,
    recipients       integer      NOT NULL DEFAULT 0 CHECK (recipients >= 0),
    status           varchar(10)  NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'ended')),
    ended_by         varchar(120),
    ended_at         timestamptz,
    version          bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, code_id) REFERENCES hospital_operations.emergency_code (tenant_id, id),
    CONSTRAINT emergency_code_broadcast_ended CHECK ((status = 'ended') = (ended_at IS NOT NULL) AND (ended_by IS NULL) = (ended_at IS NULL))
);
CREATE INDEX emergency_code_broadcast_active_idx ON hospital_operations.emergency_code_broadcast (tenant_id, status, facility_id, raised_at DESC, id DESC);
SELECT platform.enable_tenant_rls('hospital_operations.emergency_code_broadcast');
GRANT SELECT, INSERT, UPDATE ON hospital_operations.emergency_code_broadcast TO opes_app;

CREATE TABLE hospital_operations.emergency_code_ack (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    broadcast_id     varchar(120) NOT NULL,
    actor_id         varchar(120) NOT NULL,
    acknowledged_at  timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, broadcast_id, actor_id),
    FOREIGN KEY (tenant_id, broadcast_id) REFERENCES hospital_operations.emergency_code_broadcast (tenant_id, id)
);
SELECT platform.enable_tenant_rls('hospital_operations.emergency_code_ack');
GRANT SELECT, INSERT ON hospital_operations.emergency_code_ack TO opes_app;   -- append-only
