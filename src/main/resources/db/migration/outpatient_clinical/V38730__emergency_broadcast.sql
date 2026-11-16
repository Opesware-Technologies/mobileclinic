-- Module 20 emergency broadcast (code blue/red/yellow/black/pink, trauma), server-side port of the TypeScript emergencyBroadcastService (localStorage + BroadcastChannel).
-- Checklist templates are clinic configuration (EMPTY by default: the TypeScript hard-coded checklists, phone numbers and agencies are NOT shipped). A broadcast snapshots the
-- template of its code at trigger time. Patient NAME is never stored (the TypeScript copied it); only the patient id. Rows are never deleted.
CREATE TABLE outpatient_clinical.emergency_checklist_template (
    tenant_id   varchar(64) NOT NULL REFERENCES platform.tenants (tenant_id),
    code_type   varchar(20) NOT NULL CHECK (code_type IN ('code_blue', 'code_red', 'code_yellow', 'code_black', 'code_pink', 'trauma')),
    items       jsonb       NOT NULL CHECK (jsonb_typeof(items) = 'array' AND jsonb_array_length(items) <= 30),
    updated_by  varchar(120) NOT NULL,
    updated_at  timestamptz NOT NULL,
    version     bigint      NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, code_type)
);
SELECT platform.enable_tenant_rls('outpatient_clinical.emergency_checklist_template');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.emergency_checklist_template TO opes_app;

CREATE TABLE outpatient_clinical.emergency_broadcast (
    tenant_id     varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120)  NOT NULL,
    facility_id   varchar(64)   NOT NULL,
    code_type     varchar(20)   NOT NULL CHECK (code_type IN ('code_blue', 'code_red', 'code_yellow', 'code_black', 'code_pink', 'trauma')),
    title         varchar(200)  NOT NULL CHECK (btrim(title) <> ''),
    location      varchar(200)  NOT NULL CHECK (btrim(location) <> ''),
    ward_id       varchar(120),
    patient_id    varchar(120),
    notes         varchar(2000),
    status        varchar(12)   NOT NULL CHECK (status IN ('active', 'acknowledged', 'resolved')),
    initiated_by  varchar(120)  NOT NULL,
    initiated_role varchar(60)  NOT NULL,
    initiated_at  timestamptz   NOT NULL,
    resolved_by   varchar(120),
    resolved_at   timestamptz,
    updated_at    timestamptz   NOT NULL,
    version       bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK ((status = 'resolved') = (resolved_by IS NOT NULL AND resolved_at IS NOT NULL))
);
CREATE INDEX emergency_broadcast_page_idx ON outpatient_clinical.emergency_broadcast (tenant_id, facility_id, initiated_at DESC, id DESC);
CREATE INDEX emergency_broadcast_status_idx ON outpatient_clinical.emergency_broadcast (tenant_id, status, initiated_at DESC);
SELECT platform.enable_tenant_rls('outpatient_clinical.emergency_broadcast');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.emergency_broadcast TO opes_app;

CREATE TABLE outpatient_clinical.emergency_broadcast_ack (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    broadcast_id  varchar(120) NOT NULL,
    actor_id      varchar(120) NOT NULL,
    role          varchar(60)  NOT NULL,
    acknowledged_at timestamptz NOT NULL,
    PRIMARY KEY (tenant_id, broadcast_id, actor_id),
    FOREIGN KEY (tenant_id, broadcast_id) REFERENCES outpatient_clinical.emergency_broadcast (tenant_id, id)
);
SELECT platform.enable_tenant_rls('outpatient_clinical.emergency_broadcast_ack');
GRANT SELECT, INSERT ON outpatient_clinical.emergency_broadcast_ack TO opes_app;

CREATE TABLE outpatient_clinical.emergency_broadcast_item (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    broadcast_id  varchar(120) NOT NULL,
    item_id       varchar(20)  NOT NULL,
    position      int          NOT NULL,
    label         varchar(300) NOT NULL,
    checked       boolean      NOT NULL DEFAULT false,
    checked_by    varchar(120),
    checked_at    timestamptz,
    PRIMARY KEY (tenant_id, broadcast_id, item_id),
    FOREIGN KEY (tenant_id, broadcast_id) REFERENCES outpatient_clinical.emergency_broadcast (tenant_id, id),
    CHECK (checked = (checked_by IS NOT NULL AND checked_at IS NOT NULL))
);
SELECT platform.enable_tenant_rls('outpatient_clinical.emergency_broadcast_item');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.emergency_broadcast_item TO opes_app;
