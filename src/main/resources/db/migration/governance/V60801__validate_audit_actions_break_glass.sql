-- Validates the audit_action_vocabulary CHECK added NOT VALID in V60800 in its own transaction (SHARE UPDATE EXCLUSIVE: audit inserts and reads continue).
ALTER TABLE governance.audit_entry VALIDATE CONSTRAINT audit_action_vocabulary;
