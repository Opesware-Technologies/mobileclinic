-- Pass 4B: typed, append-only, hash-chained audit trail. Source: TypeScript AuditLogEntry / logActivity (offlineSqlEngine.ts:3676-3705, types/index.ts:305-320,555-566)
-- and PlatformGlobalAuditEntry / recordGlobalAuditLog (offlineSqlEngine.ts:4172-4205, types/index.ts:811-822). Vocabularies are copied verbatim.
-- New safeguards (not in TypeScript): rows can never be updated or deleted (no grant + trigger); a per-tenant SHA-256 chain makes tampering detectable
-- (TypeScript's securityHash was a 32-bit string hash padded with 'a'); the actor is the authenticated actor (TypeScript fell back to a hard-coded person).

CREATE TABLE governance.audit_entry (
    tenant_id     varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id            uuid          NOT NULL,
    chain         varchar(10)   NOT NULL CHECK (chain IN ('tenant', 'platform')),
    seq           bigint        NOT NULL CHECK (seq >= 1),
    occurred_at   timestamptz   NOT NULL,
    facility_id   varchar(64),
    facility_name varchar(200),
    actor_id      varchar(120)  NOT NULL CHECK (btrim(actor_id) <> ''),
    actor_roles   varchar(200)  NOT NULL,
    action        varchar(40)   NOT NULL,
    entity_id     varchar(200),
    details       varchar(1000) NOT NULL CHECK (btrim(details) <> ''),
    status        varchar(10)   NOT NULL CHECK (status IN ('success', 'failure')),
    ip_address    varchar(64),
    prev_hash     char(64)      NOT NULL,
    entry_hash    char(64)      NOT NULL,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT audit_seq_uq UNIQUE (tenant_id, chain, seq),
    CONSTRAINT audit_action_vocabulary CHECK (
        (chain = 'tenant' AND action IN (
            'LOGIN', 'LOGOUT', 'CREATE_PATIENT', 'UPDATE_PATIENT', 'DELETE_PATIENT', 'GENERATE_DOCUMENT', 'CREATE_ENCOUNTER', 'CREATE_TRIAGE',
            'EXPORT_DATA', 'IMPORT_DATA', 'UPDATE_SYSTEM_CONFIG', 'RESTOCK_INVENTORY', 'DISPENSE_INVENTORY', 'VERIFY_INSURANCE', 'ENROLL_INSURANCE',
            'BOOK_RESOURCE', 'CREATE_SHIFT', 'CREATE_LAB_ORDER', 'UPDATE_LAB_ORDER', 'DELETE_LAB_ORDER', 'CREATE_INVOICE', 'RECORD_PAYMENT',
            'UPDATE_FACILITY', 'CREATE_STAFF', 'UPDATE_STAFF', 'DELETE_STAFF', 'UPDATE_TARIFF', 'UPDATE_RBAC', 'CREATE_TENANT', 'UPDATE_TENANT',
            'DELETE_TENANT', 'IMPERSONATE_TENANT', 'ISSUE_PRISE_EN_CHARGE', 'CREATE_PAYER_CONVENTION', 'OPEN_CASHIER_SHIFT', 'CLOSE_CASHIER_SHIFT',
            'GENERATE_PAYSLIP', 'DECLARE_CNPS_DIPE', 'CREATE_FORM_VERSION', 'SUBMIT_VERSIONED_FORM', 'UPDATE_WORKFLOW_RULE', 'ADD_TERMINOLOGY_CONCEPT',
            'DISPATCH_NOTIFICATION_TEMPLATE', 'CREATE_CHANGE_REQUEST'))
        OR
        (chain = 'platform' AND action IN (
            'FACILITY_PROVISIONED', 'CONFIG_UPDATED', 'ADMIN_LOGIN', 'SUBSCRIPTION_CHANGE', 'STATUS_TOGGLED', 'CLINICAL_ACCESS', 'SCHEMA_MIGRATION',
            'DISPENSATION_AUDIT'))
    )
);
CREATE INDEX audit_entry_entity_ix ON governance.audit_entry (tenant_id, entity_id) WHERE entity_id IS NOT NULL;

-- last link of each chain; locked FOR UPDATE by the writer so concurrent appends serialise and the chain cannot fork
CREATE TABLE governance.audit_chain_head (
    tenant_id varchar(64) NOT NULL REFERENCES platform.tenants (tenant_id),
    chain     varchar(10) NOT NULL CHECK (chain IN ('tenant', 'platform')),
    last_seq  bigint      NOT NULL CHECK (last_seq >= 0),
    last_hash char(64)    NOT NULL,
    PRIMARY KEY (tenant_id, chain)
);

CREATE FUNCTION governance.audit_entry_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'governance.audit_entry is append-only' USING ERRCODE = 'insufficient_privilege';
END
$$;
CREATE TRIGGER audit_entry_no_update_delete BEFORE UPDATE OR DELETE ON governance.audit_entry
    FOR EACH ROW EXECUTE FUNCTION governance.audit_entry_immutable();
CREATE TRIGGER audit_entry_no_truncate BEFORE TRUNCATE ON governance.audit_entry
    FOR EACH STATEMENT EXECUTE FUNCTION governance.audit_entry_immutable();

SELECT platform.enable_tenant_rls('governance.audit_entry');
SELECT platform.enable_tenant_rls('governance.audit_chain_head');
GRANT SELECT, INSERT ON governance.audit_entry TO opes_app;                    -- append-only: no UPDATE/DELETE
GRANT SELECT, INSERT, UPDATE ON governance.audit_chain_head TO opes_app;
