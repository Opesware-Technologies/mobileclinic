-- Validates the V60642 hash-version shape constraint in its own transaction (SHARE UPDATE EXCLUSIVE: appends continue during the scan).
ALTER TABLE governance.audit_entry VALIDATE CONSTRAINT audit_entry_v1_has_no_structured_fields;
