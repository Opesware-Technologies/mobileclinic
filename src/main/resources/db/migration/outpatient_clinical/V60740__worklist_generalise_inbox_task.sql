-- Unified per-person worklist (wave 6). Generalises clinician_inbox_task instead of adding a third store: it already is "a task assigned to one clinician,
-- per patient, with priority, facility scope, RLS, optimistic version and an outbox"; the chat-ack and result-loop paths now upsert into it, deduplicated by
-- source. Legacy columns (status pending|signed|escalated, signed_by/at) and the /clinician-inbox-tasks endpoints keep working; work_status is the worklist view
-- and the two are kept in step by a trigger (pending|escalated -> todo, signed <-> done). Nothing is ever deleted.
ALTER TABLE outpatient_clinical.clinician_inbox_task DROP CONSTRAINT IF EXISTS clinician_inbox_task_task_type_check;
ALTER TABLE outpatient_clinical.clinician_inbox_task ADD CONSTRAINT clinician_inbox_task_task_type_check
    CHECK (task_type IN ('result_sign_off', 'resident_cosign', 'verbal_order', 'shift_handoff', 'follow_up'));

ALTER TABLE outpatient_clinical.clinician_inbox_task
    ADD COLUMN work_status     varchar(12)  NOT NULL DEFAULT 'todo' CHECK (work_status IN ('todo', 'in_progress', 'done', 'cancelled')),
    ADD COLUMN source_type     varchar(20)  CHECK (source_type IN ('lab_result', 'imaging_result', 'prescription', 'referral', 'handover_item', 'task', 'chat_message')),
    ADD COLUMN source_id       varchar(300),
    ADD COLUMN source_version  varchar(64),
    ADD COLUMN origin          varchar(12)  NOT NULL DEFAULT 'manual' CHECK (origin IN ('result_loop', 'chat', 'manual', 'rule')),
    ADD COLUMN conversation_id varchar(120),
    ADD COLUMN chat_message_id varchar(120),
    ADD COLUMN acknowledged_at timestamptz,
    ADD COLUMN acknowledged_by varchar(120),
    ADD COLUMN started_at      timestamptz,
    ADD COLUMN started_by      varchar(120),
    ADD COLUMN completed_at    timestamptz,
    ADD COLUMN completed_by    varchar(120),
    ADD COLUMN completion_note varchar(1000),
    ADD CONSTRAINT clinician_inbox_task_source_pair_ck CHECK ((source_type IS NULL) = (source_id IS NULL)),
    ADD CONSTRAINT clinician_inbox_task_ack_pair_ck CHECK ((acknowledged_at IS NULL) = (acknowledged_by IS NULL)),
    ADD CONSTRAINT clinician_inbox_task_done_ck CHECK ((work_status = 'done') = (completed_at IS NOT NULL AND completed_by IS NOT NULL));

UPDATE outpatient_clinical.clinician_inbox_task SET work_status = 'done', completed_at = signed_at, completed_by = signed_by WHERE status = 'signed';
UPDATE outpatient_clinical.clinician_inbox_task t SET origin = 'rule'
 WHERE EXISTS (SELECT 1 FROM outpatient_clinical.clinician_inbox_task_source s WHERE s.tenant_id = t.tenant_id AND s.task_id = t.id);

-- Legacy <-> worklist status in step, whichever API wrote the row.
CREATE OR REPLACE FUNCTION outpatient_clinical.clinician_inbox_task_sync_status() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status = 'signed' AND NEW.work_status <> 'done' AND (TG_OP = 'INSERT' OR OLD.status <> 'signed') THEN
        NEW.work_status := 'done'; NEW.completed_at := NEW.signed_at; NEW.completed_by := NEW.signed_by;
    ELSIF NEW.work_status = 'done' AND NEW.status <> 'signed' THEN
        NEW.status := 'signed'; NEW.signed_at := NEW.completed_at; NEW.signed_by := NEW.completed_by;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER clinician_inbox_task_sync_status BEFORE INSERT OR UPDATE ON outpatient_clinical.clinician_inbox_task
    FOR EACH ROW EXECUTE FUNCTION outpatient_clinical.clinician_inbox_task_sync_status();

-- Dedupe key: one OPEN item per (assignee, source). Done/cancelled items stay as history.
CREATE UNIQUE INDEX clinician_inbox_task_open_source_uq ON outpatient_clinical.clinician_inbox_task (tenant_id, assigned_clinician, source_type, source_id)
    WHERE source_type IS NOT NULL AND work_status IN ('todo', 'in_progress');
CREATE INDEX clinician_inbox_task_mine_idx ON outpatient_clinical.clinician_inbox_task (tenant_id, assigned_clinician, work_status, created_at DESC, id DESC);

CREATE TABLE outpatient_clinical.worklist_item_link (
    tenant_id  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id         varchar(120) NOT NULL,
    item_id    varchar(120) NOT NULL,
    link_type  varchar(20)  NOT NULL CHECK (link_type IN ('chat_message', 'result_ack', 'note')),
    ref_id     varchar(300) NOT NULL CHECK (btrim(ref_id) <> ''),
    created_by varchar(120) NOT NULL,
    created_at timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, item_id) REFERENCES outpatient_clinical.clinician_inbox_task (tenant_id, id),
    UNIQUE (tenant_id, item_id, link_type, ref_id)
);
CREATE INDEX worklist_item_link_item_time_idx ON outpatient_clinical.worklist_item_link (tenant_id, item_id, created_at, id);
SELECT platform.enable_tenant_rls('outpatient_clinical.worklist_item_link');
GRANT SELECT, INSERT ON outpatient_clinical.worklist_item_link TO opes_app;   -- never updated or deleted
