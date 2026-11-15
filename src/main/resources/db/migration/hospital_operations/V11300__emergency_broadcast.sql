-- Pass 10E (D483-D487): emergency broadcast (code blue/red/yellow/black/pink/trauma), previously browser-only (localStorage + BroadcastChannel).
-- Source: TypeScript EmergencyBroadcast (src/types/index.ts:583-602) and EmergencyBroadcastService (src/services/emergencyBroadcastService.ts).
-- Status vocabulary is the TypeScript one ('active' | 'acknowledged' | 'resolved'). delivery_status is NOT in the TypeScript: it is the server's honest delivery
-- state and can only be 'queued' (no push channel exists; a future dispatcher must change this CHECK in its own migration, never fake 'delivered').

CREATE TABLE hospital_operations.emergency_broadcast (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    code_type          varchar(12)  NOT NULL CHECK (code_type IN ('code_blue', 'code_red', 'code_yellow', 'code_black', 'code_pink', 'trauma')),
    title              varchar(300) NOT NULL CHECK (btrim(title) <> ''),
    location           varchar(300) NOT NULL CHECK (btrim(location) <> ''),
    ward_id            varchar(120),
    patient_id         varchar(120),
    patient_name       varchar(300),
    initiator_name     varchar(200) NOT NULL CHECK (btrim(initiator_name) <> ''),
    initiator_role     varchar(100) NOT NULL CHECK (btrim(initiator_role) <> ''),
    initiated_by_actor varchar(120) NOT NULL,
    initiated_at       timestamptz  NOT NULL,
    notes              varchar(2000),
    status             varchar(12)  NOT NULL CHECK (status IN ('active', 'acknowledged', 'resolved')),
    resolved_at        timestamptz,
    resolved_by        varchar(200),
    delivery_status    varchar(10)  NOT NULL DEFAULT 'queued' CHECK (delivery_status = 'queued'),
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT emergency_resolved_consistent CHECK ((status = 'resolved') = (resolved_at IS NOT NULL))
);
CREATE INDEX emergency_broadcast_page_idx ON hospital_operations.emergency_broadcast (tenant_id, initiated_at DESC, id DESC);
CREATE INDEX emergency_broadcast_status_idx ON hospital_operations.emergency_broadcast (tenant_id, status, initiated_at DESC, id DESC);

-- acknowledgedBy: one row per responder name (the TypeScript de-duplicates by name); insert-only.
CREATE TABLE hospital_operations.emergency_broadcast_ack (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    broadcast_id  varchar(120) NOT NULL,
    name          varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    role          varchar(100) NOT NULL,
    acknowledged_at timestamptz NOT NULL,
    PRIMARY KEY (tenant_id, broadcast_id, name),
    FOREIGN KEY (tenant_id, broadcast_id) REFERENCES hospital_operations.emergency_broadcast (tenant_id, id)
);

CREATE TABLE hospital_operations.emergency_broadcast_checklist (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    broadcast_id  varchar(120) NOT NULL,
    item_id       varchar(120) NOT NULL,
    position      integer      NOT NULL CHECK (position >= 0),
    label         varchar(300) NOT NULL CHECK (btrim(label) <> ''),
    checked       boolean      NOT NULL DEFAULT false,
    checked_by    varchar(200),
    checked_at    timestamptz,
    PRIMARY KEY (tenant_id, broadcast_id, item_id),
    FOREIGN KEY (tenant_id, broadcast_id) REFERENCES hospital_operations.emergency_broadcast (tenant_id, id),
    CONSTRAINT emergency_checked_consistent CHECK (checked OR (checked_by IS NULL AND checked_at IS NULL))
);

SELECT platform.enable_tenant_rls('hospital_operations.emergency_broadcast');
SELECT platform.enable_tenant_rls('hospital_operations.emergency_broadcast_ack');
SELECT platform.enable_tenant_rls('hospital_operations.emergency_broadcast_checklist');
GRANT SELECT, INSERT, UPDATE ON hospital_operations.emergency_broadcast TO opes_app;           -- never DELETE: a broadcast is resolved, not removed
GRANT SELECT, INSERT ON hospital_operations.emergency_broadcast_ack TO opes_app;               -- append-only
GRANT SELECT, INSERT, UPDATE ON hospital_operations.emergency_broadcast_checklist TO opes_app; -- checked / checked_by / checked_at only (by the service)
