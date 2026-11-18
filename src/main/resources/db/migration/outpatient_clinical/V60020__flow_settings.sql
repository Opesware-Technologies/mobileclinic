-- G1 modules 2, 3, 7 (D1300): clinic-configurable flow settings, versioned with an append-only history. Every row is an owner/clinic decision;
-- NO row is seeded, so every setting is UNSET by default (no overbooking, no reminders, no wait target, no follow-up horizon).
CREATE TABLE outpatient_clinical.flow_setting (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    setting_key varchar(64)  NOT NULL CHECK (setting_key IN ('overbooking_limit', 'reminder_lead_minutes', 'recurrence_max_occurrences',
                                                            'wait_target_minutes', 'queue_timezone', 'referral_followup_days')),
    value_text  varchar(64)  NOT NULL CHECK (btrim(value_text) <> ''),
    decision_reference varchar(300) NOT NULL CHECK (btrim(decision_reference) <> ''),
    updated_by  varchar(120) NOT NULL,
    updated_at  timestamptz  NOT NULL,
    version     bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, setting_key)
);
CREATE TABLE outpatient_clinical.flow_setting_history (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    setting_key varchar(64)  NOT NULL,
    version     bigint       NOT NULL,
    value_text  varchar(64)  NOT NULL,
    decision_reference varchar(300) NOT NULL,
    changed_by  varchar(120) NOT NULL,
    changed_at  timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, setting_key, version)
);
SELECT platform.enable_tenant_rls('outpatient_clinical.flow_setting');
SELECT platform.enable_tenant_rls('outpatient_clinical.flow_setting_history');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.flow_setting TO opes_app;   -- never deleted
GRANT SELECT, INSERT ON outpatient_clinical.flow_setting_history TO opes_app;   -- append-only
