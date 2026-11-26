-- Alerting standard (wave 6). Synthetic data only in tests. No clinical number is shipped: every interval below is the clinic's choice.
-- 1) Critical-result escalation ladder on the existing setting (C-12). Timeline from release, all minutes chosen by the clinic:
--    level 3 = re-alert the ordering clinician at critical_ack_minutes;
--    level 1 = next level (escalate_to_actor, or the on-call holders of escalate_to_role at the facility) at critical_ack_minutes + next_level_delay_minutes
--              (NULL = 0: same run, after the owner re-alert; default marked "verification required");
--    level 2 = charge person (charge_actor) at critical_ack_minutes + charge_delay_minutes, only when a charge person is configured.
ALTER TABLE outpatient_clinical.result_escalation_setting
    ALTER COLUMN escalate_to_actor DROP NOT NULL,
    ADD COLUMN escalate_to_role         varchar(40)  CHECK (escalate_to_role IS NULL OR escalate_to_role IN ('clinician', 'triage_nurse', 'admin')),
    ADD COLUMN next_level_delay_minutes integer      CHECK (next_level_delay_minutes BETWEEN 0 AND 10080),
    ADD COLUMN charge_actor             varchar(120) CHECK (charge_actor IS NULL OR btrim(charge_actor) <> ''),
    ADD COLUMN charge_delay_minutes     integer      CHECK (charge_delay_minutes BETWEEN 1 AND 10080),
    ADD CONSTRAINT result_escalation_next_level_target CHECK (escalate_to_actor IS NOT NULL OR escalate_to_role IS NOT NULL),
    ADD CONSTRAINT result_escalation_charge_pair CHECK ((charge_actor IS NULL) = (charge_delay_minutes IS NULL));

ALTER TABLE outpatient_clinical.result_routing DROP CONSTRAINT IF EXISTS result_routing_level_check;
ALTER TABLE outpatient_clinical.result_routing ADD CONSTRAINT result_routing_level_check CHECK (level IN (0, 1, 2, 3));

-- 2) NEWS2 alert window for the dashboard early-warning tiles and the pinned alert strip. No row = "not configured" (nothing is counted).
--    The escalation thresholds are NOT stored here: they are the trigger codes the clinic configured in inpatient_acute.news2_escalation_level.
CREATE TABLE outpatient_clinical.news2_alert_setting (
    tenant_id                     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    alert_window_minutes          integer      NOT NULL CHECK (alert_window_minutes BETWEEN 1 AND 10080),
    observation_interval_minutes  integer      CHECK (observation_interval_minutes BETWEEN 1 AND 10080),
    updated_by                    varchar(120) NOT NULL,
    updated_at                    timestamptz  NOT NULL,
    version                       bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id)
);
SELECT platform.enable_tenant_rls('outpatient_clinical.news2_alert_setting');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.news2_alert_setting TO opes_app;
