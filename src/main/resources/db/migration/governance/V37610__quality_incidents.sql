-- G3 module 76 Incident, Risk & Quality (D1421-D1429). Greenfield from the blueprint lifecycle:
--   incident reported (anonymous allowed) -> severity triaged -> investigated (RCA) -> actions (CAPA) -> closed -> lessons shared.
-- NO clinical rule is invented: severity levels (code, label, rank, whether an RCA is required) are clinic CONFIGURATION, versioned and audited, and ship EMPTY.
-- Anonymous reports store no reporter id at all. Nothing here defines a threshold, a deadline, a fee or a price.
CREATE TABLE governance.quality_severity_level (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    code         varchar(40)  NOT NULL CHECK (code ~ '^[a-z][a-z0-9_]{0,39}$'),
    label_en     varchar(120) NOT NULL CHECK (btrim(label_en) <> ''),
    label_fr     varchar(120) NOT NULL CHECK (btrim(label_fr) <> ''),
    rank         integer      NOT NULL CHECK (rank >= 0),
    requires_rca boolean      NOT NULL DEFAULT false,
    active       boolean      NOT NULL DEFAULT true,
    updated_by   varchar(120) NOT NULL,
    updated_at   timestamptz  NOT NULL,
    version      bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, code)
);
-- every change of the configuration keeps the earlier version (insert-only)
CREATE TABLE governance.quality_severity_level_history (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    code         varchar(40)  NOT NULL,
    version      bigint       NOT NULL,
    label_en     varchar(120) NOT NULL,
    label_fr     varchar(120) NOT NULL,
    rank         integer      NOT NULL,
    requires_rca boolean      NOT NULL,
    active       boolean      NOT NULL,
    changed_by   varchar(120) NOT NULL,
    changed_at   timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, code, version)
);

CREATE TABLE governance.quality_incident (
    tenant_id        varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id               varchar(120)  NOT NULL,
    facility_id      varchar(64)   NOT NULL,
    incident_type    varchar(30)   NOT NULL CHECK (incident_type IN ('adverse_event', 'near_miss', 'medication_error', 'other')),
    anonymous        boolean       NOT NULL DEFAULT false,
    reported_by      varchar(120),                                  -- NULL for an anonymous report: the reporter is never stored
    patient_id       varchar(120),
    occurred_at      timestamptz   NOT NULL,
    location         varchar(200),
    description      varchar(4000) NOT NULL CHECK (btrim(description) <> ''),
    status           varchar(20)   NOT NULL CHECK (status IN ('reported', 'triaged', 'investigating', 'actions', 'closed')),
    severity_code    varchar(40),
    severity_version bigint,                                        -- the configuration version the triage used
    triaged_by       varchar(120),
    triaged_at       timestamptz,
    closed_by        varchar(120),
    closed_at        timestamptz,
    closure_summary  varchar(2000),
    lessons          varchar(4000),
    lessons_shared_by varchar(120),
    lessons_shared_at timestamptz,
    created_at       timestamptz   NOT NULL,
    updated_at       timestamptz   NOT NULL,
    version          bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, severity_code) REFERENCES governance.quality_severity_level (tenant_id, code),
    CHECK (anonymous = (reported_by IS NULL)),
    CHECK (status = 'reported' OR (severity_code IS NOT NULL AND triaged_by IS NOT NULL AND triaged_at IS NOT NULL)),
    CHECK ((status = 'closed') = (closed_by IS NOT NULL AND closed_at IS NOT NULL AND closure_summary IS NOT NULL)),
    CHECK (lessons_shared_at IS NULL OR status = 'closed')
);
CREATE INDEX quality_incident_page_idx ON governance.quality_incident (tenant_id, facility_id, status, created_at DESC, id DESC);
CREATE INDEX quality_incident_patient_idx ON governance.quality_incident (tenant_id, patient_id, created_at DESC) WHERE patient_id IS NOT NULL;

-- the root cause analysis of an incident (one per incident); the method is free text, no method is imposed
CREATE TABLE governance.quality_rca (
    tenant_id    varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    incident_id  varchar(120)  NOT NULL,
    method       varchar(200),
    findings     varchar(4000) NOT NULL CHECK (btrim(findings) <> ''),
    root_causes  varchar(4000) NOT NULL CHECK (btrim(root_causes) <> ''),
    completed_by varchar(120)  NOT NULL,
    completed_at timestamptz   NOT NULL,
    updated_at   timestamptz   NOT NULL,
    PRIMARY KEY (tenant_id, incident_id),
    FOREIGN KEY (tenant_id, incident_id) REFERENCES governance.quality_incident (tenant_id, id)
);

CREATE TABLE governance.quality_capa (
    tenant_id    varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120)  NOT NULL,
    incident_id  varchar(120)  NOT NULL,
    kind         varchar(12)   NOT NULL CHECK (kind IN ('corrective', 'preventive')),
    description  varchar(2000) NOT NULL CHECK (btrim(description) <> ''),
    owner_id     varchar(120)  NOT NULL CHECK (btrim(owner_id) <> ''),
    due_date     date          NOT NULL,                              -- entered by the quality lead; no default deadline exists
    status       varchar(12)   NOT NULL CHECK (status IN ('open', 'in_progress', 'done', 'cancelled')),
    completion_note varchar(2000),
    completed_at timestamptz,
    created_by   varchar(120)  NOT NULL,
    created_at   timestamptz   NOT NULL,
    updated_at   timestamptz   NOT NULL,
    version      bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, incident_id) REFERENCES governance.quality_incident (tenant_id, id),
    CHECK ((status IN ('done', 'cancelled')) = (completed_at IS NOT NULL)),
    CHECK (status <> 'done' OR btrim(coalesce(completion_note, '')) <> '')
);
CREATE INDEX quality_capa_incident_idx ON governance.quality_capa (tenant_id, incident_id, created_at, id);
CREATE INDEX quality_capa_owner_idx ON governance.quality_capa (tenant_id, owner_id, status, due_date);

SELECT platform.enable_tenant_rls('governance.quality_severity_level');
SELECT platform.enable_tenant_rls('governance.quality_severity_level_history');
SELECT platform.enable_tenant_rls('governance.quality_incident');
SELECT platform.enable_tenant_rls('governance.quality_rca');
SELECT platform.enable_tenant_rls('governance.quality_capa');
GRANT SELECT, INSERT, UPDATE ON governance.quality_severity_level TO opes_app;      -- deactivated, never deleted
GRANT SELECT, INSERT ON governance.quality_severity_level_history TO opes_app;      -- append-only
GRANT SELECT, INSERT, UPDATE ON governance.quality_incident TO opes_app;            -- never deleted
GRANT SELECT, INSERT, UPDATE ON governance.quality_rca TO opes_app;
GRANT SELECT, INSERT, UPDATE ON governance.quality_capa TO opes_app;                -- cancelled, never deleted
