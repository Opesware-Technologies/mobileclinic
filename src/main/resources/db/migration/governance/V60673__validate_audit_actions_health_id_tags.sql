-- Validates the audit_action_vocabulary CHECK added NOT VALID in V60672 (separate transaction: SHARE UPDATE EXCLUSIVE only, audit writes continue).
ALTER TABLE governance.audit_entry VALIDATE CONSTRAINT audit_action_vocabulary;
