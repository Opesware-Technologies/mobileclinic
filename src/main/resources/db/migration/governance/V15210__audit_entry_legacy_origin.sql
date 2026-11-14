-- Pass 6J (D212): legacy audit import. Two NULLABLE columns, both NULL on every live entry (existing rows are untouched and keep their hashes).
-- legacy_id: the TypeScript AuditLogEntry.id / PlatformGlobalAuditEntry.id verbatim; NOT NULL marks an entry imported from the legacy browser export.
-- legacy_actor_name: the legacy actor display (userName / actorName) verbatim. Both are covered by the SHA-256 chain hash when present
-- (AuditEntries.canonical appends them only for legacy rows), so marking or un-marking a row afterwards is detected by verification.
-- No new grant: the app role keeps SELECT, INSERT only; the append-only trigger still applies.
ALTER TABLE governance.audit_entry ADD COLUMN legacy_id varchar(120);
ALTER TABLE governance.audit_entry ADD COLUMN legacy_actor_name varchar(200);
ALTER TABLE governance.audit_entry ADD CONSTRAINT audit_legacy_pair CHECK (legacy_actor_name IS NULL OR legacy_id IS NOT NULL);
CREATE UNIQUE INDEX audit_entry_legacy_uq ON governance.audit_entry (tenant_id, chain, legacy_id) WHERE legacy_id IS NOT NULL;
