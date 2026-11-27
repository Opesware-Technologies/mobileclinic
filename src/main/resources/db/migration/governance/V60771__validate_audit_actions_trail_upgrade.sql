-- Validates the V60770 vocabulary constraint in its own transaction (SHARE UPDATE EXCLUSIVE: audit appends continue while existing rows are checked).
ALTER TABLE governance.audit_entry VALIDATE CONSTRAINT audit_action_vocabulary;
