-- consent_status drives cross-facility research eligibility (only 'active').
CREATE TABLE research_ctms.licensing_agreements (
    tenant_id      varchar(64) NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id    varchar(64) NOT NULL,
    consent_status varchar(20) NOT NULL DEFAULT 'pending',
    updated_at     timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, facility_id)
);
CREATE TABLE research_ctms.study_protocol_salts (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    protocol_id varchar(120) NOT NULL,
    key_version int          NOT NULL DEFAULT 1,
    salt        varchar(128) NOT NULL,
    created_by  varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, protocol_id)
);
CREATE TABLE research_ctms.export_audit_log (
    audit_id      uuid         PRIMARY KEY,
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    actor_id      varchar(120) NOT NULL,
    mode          varchar(20)  NOT NULL,
    cross_facility boolean     NOT NULL DEFAULT false,
    facility_ids  text         NOT NULL DEFAULT '',
    record_count  int          NOT NULL,
    created_at    timestamptz  NOT NULL DEFAULT now()
);
SELECT platform.enable_tenant_rls('research_ctms.licensing_agreements');
SELECT platform.enable_tenant_rls('research_ctms.study_protocol_salts');
SELECT platform.enable_tenant_rls('research_ctms.export_audit_log');
GRANT SELECT, INSERT, UPDATE ON research_ctms.licensing_agreements TO opes_app;
GRANT SELECT, INSERT, UPDATE ON research_ctms.study_protocol_salts TO opes_app;
GRANT SELECT, INSERT ON research_ctms.export_audit_log TO opes_app;
