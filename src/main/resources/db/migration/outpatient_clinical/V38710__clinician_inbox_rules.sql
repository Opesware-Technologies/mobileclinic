-- Module 6 (task creation, owner decision: the clinic configures which event types create inbox tasks; EMPTY by default, nothing is hard-coded).
-- A rule maps an event type code to a task type, priority, assignee mode and bilingual summary. Rules are versioned in place (If-Match) and never deleted.
-- Dedup: one task per (event_type, source_id) so a replayed event never creates a second task.
CREATE TABLE outpatient_clinical.clinician_inbox_rule (
    tenant_id      varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    event_type     varchar(80)   NOT NULL CHECK (event_type ~ '^[a-z][a-z0-9_.]{0,79}$'),
    task_type      varchar(20)   NOT NULL CHECK (task_type IN ('result_sign_off', 'resident_cosign', 'verbal_order', 'shift_handoff')),
    priority       varchar(10)   NOT NULL CHECK (priority IN ('critical', 'high', 'routine')),
    assignee_mode  varchar(10)   NOT NULL CHECK (assignee_mode IN ('fixed', 'supplied')),
    assignee       varchar(120),
    summary_en     varchar(1000) NOT NULL CHECK (btrim(summary_en) <> ''),
    summary_fr     varchar(1000) NOT NULL CHECK (btrim(summary_fr) <> ''),
    active         boolean       NOT NULL,
    updated_by     varchar(120)  NOT NULL,
    updated_at     timestamptz   NOT NULL,
    version        bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, event_type),
    CHECK ((assignee_mode = 'fixed') = (assignee IS NOT NULL AND btrim(assignee) <> ''))
);
SELECT platform.enable_tenant_rls('outpatient_clinical.clinician_inbox_rule');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.clinician_inbox_rule TO opes_app;

CREATE TABLE outpatient_clinical.clinician_inbox_task_source (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    event_type  varchar(80)  NOT NULL,
    source_id   varchar(120) NOT NULL,
    task_id     varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, event_type, source_id),
    FOREIGN KEY (tenant_id, task_id) REFERENCES outpatient_clinical.clinician_inbox_task (tenant_id, id)
);
CREATE INDEX clinician_inbox_task_source_task_idx ON outpatient_clinical.clinician_inbox_task_source (tenant_id, task_id);
SELECT platform.enable_tenant_rls('outpatient_clinical.clinician_inbox_task_source');
GRANT SELECT, INSERT ON outpatient_clinical.clinician_inbox_task_source TO opes_app;
