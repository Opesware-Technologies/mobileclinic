-- Pass 6L (D260): append-only resolution record for the offline-sync human review queue (platform.sync_review_queue, V1002).
-- A queued item is resolved exactly once; the decision, the resolving actor, an optional note and the resulting sync version are kept forever.
CREATE TABLE platform.sync_review_resolution (
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    review_id      uuid         NOT NULL REFERENCES platform.sync_review_queue (review_id),
    decision       varchar(20)  NOT NULL CHECK (decision IN ('accept_server', 'reapply_client', 'reject')),
    resolved_by    varchar(120) NOT NULL CHECK (btrim(resolved_by) <> ''),
    note           varchar(500),
    result_status  varchar(20)  NOT NULL CHECK (result_status IN ('kept_server', 'applied', 'rejected')),
    result_version bigint,
    result_detail  varchar(300),
    resolved_at    timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, review_id)
);
SELECT platform.enable_tenant_rls('platform.sync_review_resolution');
GRANT SELECT, INSERT ON platform.sync_review_resolution TO opes_app;   -- no UPDATE/DELETE: the history is append-only
CREATE INDEX sync_review_queue_status_idx ON platform.sync_review_queue (tenant_id, status, created_at, review_id);
