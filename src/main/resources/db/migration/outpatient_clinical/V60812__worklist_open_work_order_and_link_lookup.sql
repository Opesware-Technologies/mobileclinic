-- Worklist open-work view: the caller's OPEN items are paged most urgent first (critical, high, routine), then oldest first, so an old critical item is never
-- hidden behind a page of newer routine ones. The expression must stay textually identical to JdbcWorklistRepository.RANK. Done history keeps
-- clinician_inbox_task_mine_idx (newest first).
CREATE INDEX clinician_inbox_task_open_work_idx ON outpatient_clinical.clinician_inbox_task
    (tenant_id, assigned_clinician, (case priority when 'critical' then 0 when 'high' then 1 else 2 end), created_at, id)
    WHERE work_status IN ('todo', 'in_progress');

-- A replayed chat acknowledgement returns the item(s) already linked to the message instead of producing again: lookup by (link type, ref).
CREATE INDEX worklist_item_link_ref_idx ON outpatient_clinical.worklist_item_link (tenant_id, link_type, ref_id);
