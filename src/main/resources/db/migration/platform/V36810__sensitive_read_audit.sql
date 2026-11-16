-- W4 (D1105-D1108): who viewed which sensitive record. Categories are DATA (record kind -> category, per tenant). HIV and pregnancy record kinds are
-- audited even with no row here (safety rule in code); any further kind (for example a mental-health-type record) is added as a row. No value is seeded.
CREATE TABLE platform.sensitive_category (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    record_kind  varchar(60)  NOT NULL CHECK (record_kind ~ '^[a-z0-9_]{2,60}$'),
    category     varchar(40)  NOT NULL CHECK (category ~ '^[a-z0-9_]{2,40}$'),
    enabled      boolean      NOT NULL,
    changed_by   varchar(120) NOT NULL,
    changed_at   timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, record_kind)
);
CREATE TABLE platform.sensitive_read_log (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(64)  NOT NULL,
    category     varchar(40)  NOT NULL,
    record_kind  varchar(60)  NOT NULL,
    record_id    varchar(64)  NOT NULL,
    patient_id   varchar(64),
    actor_id     varchar(120) NOT NULL,
    actor_roles  varchar(300) NOT NULL,
    facility_id  varchar(64),
    access       varchar(10)  NOT NULL CHECK (access IN ('view', 'list')),
    viewed_at    timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX sensitive_read_log_time_idx    ON platform.sensitive_read_log (tenant_id, viewed_at DESC, id DESC);
CREATE INDEX sensitive_read_log_patient_idx ON platform.sensitive_read_log (tenant_id, patient_id, viewed_at DESC);
CREATE INDEX sensitive_read_log_record_idx  ON platform.sensitive_read_log (tenant_id, record_kind, record_id, viewed_at DESC);
CREATE INDEX sensitive_read_log_actor_idx   ON platform.sensitive_read_log (tenant_id, actor_id, viewed_at DESC);
SELECT platform.enable_tenant_rls('platform.sensitive_category');
SELECT platform.enable_tenant_rls('platform.sensitive_read_log');
GRANT SELECT, INSERT, UPDATE ON platform.sensitive_category TO opes_app;
GRANT SELECT, INSERT ON platform.sensitive_read_log TO opes_app;   -- append-only
