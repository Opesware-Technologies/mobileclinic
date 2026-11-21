-- Validates the audit_action_vocabulary CHECK added NOT VALID in V60591. A separate migration (= separate transaction) so the scan of governance.audit_entry
-- runs under SHARE UPDATE EXCLUSIVE only: audit inserts and reads continue meanwhile.
ALTER TABLE governance.audit_entry VALIDATE CONSTRAINT audit_action_vocabulary;
