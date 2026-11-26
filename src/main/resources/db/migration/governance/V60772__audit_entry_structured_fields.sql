-- Audit trail upgrade (feat/audit-trail): structured, PHI-free context on every new entry, all nullable.
--   before_json / after_json : changed fields only, ids and codes (the service rejects free text: scalar values must be short tokens). Stored as TEXT, not
--                              jsonb, so the exact hashed bytes are what is read back (jsonb would re-format them and break the hash).
--   purpose                  : stated reason (required by the service for BREAK_GLASS_ACCESS)
--   device_id, app_version, client_time : as reported by the client
--   hash_version             : 1 = original canonical form (every existing row, default), 2 = canonical form that also covers the six fields above.
-- ADD COLUMN with a constant default is catalogue-only (no row rewrite, the immutability trigger does not fire).
ALTER TABLE governance.audit_entry
    ADD COLUMN before_json  text         CHECK (before_json IS NULL OR (length(before_json) <= 4000 AND jsonb_typeof(before_json::jsonb) = 'object')),
    ADD COLUMN after_json   text         CHECK (after_json IS NULL OR (length(after_json) <= 4000 AND jsonb_typeof(after_json::jsonb) = 'object')),
    ADD COLUMN purpose      varchar(500),
    ADD COLUMN device_id    varchar(128) CHECK (device_id IS NULL OR device_id ~ '^[A-Za-z0-9._:-]{1,128}$'),
    ADD COLUMN app_version  varchar(40)  CHECK (app_version IS NULL OR app_version ~ '^[A-Za-z0-9.+_-]{1,40}$'),
    ADD COLUMN client_time  timestamptz,
    ADD COLUMN hash_version smallint     NOT NULL DEFAULT 1 CHECK (hash_version IN (1, 2));

ALTER TABLE governance.audit_entry ADD CONSTRAINT audit_entry_v1_has_no_structured_fields CHECK (
    hash_version = 2 OR (before_json IS NULL AND after_json IS NULL AND purpose IS NULL AND device_id IS NULL AND app_version IS NULL AND client_time IS NULL)) NOT VALID;

-- activity views: by actor (newest first) and by entity with time
CREATE INDEX audit_entry_actor_seq_ix ON governance.audit_entry (tenant_id, chain, actor_id, seq DESC);
CREATE INDEX audit_entry_entity_seq_ix ON governance.audit_entry (tenant_id, chain, entity_id, seq DESC) WHERE entity_id IS NOT NULL;
