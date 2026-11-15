-- Pass 10C, module 92 (D440-D443): delivery state for queued notifications (provider adapter ports, retries with backoff, scheduling).
-- NOT in the TypeScript (it logged every dispatch as 'delivered' without sending). A row is only 'sent' with a provider reference; nothing here can set 'delivered'.

CREATE TABLE patient_engagement.notification_delivery (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    log_id          varchar(120) NOT NULL,
    status          varchar(10)  NOT NULL CHECK (status IN ('queued', 'sent', 'failed')),
    attempts        integer      NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    scheduled_for   timestamptz,
    next_attempt_at timestamptz  NOT NULL,
    last_error      varchar(200),
    provider_ref    varchar(200),
    created_at      timestamptz  NOT NULL,
    updated_at      timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, log_id),
    FOREIGN KEY (tenant_id, log_id) REFERENCES patient_engagement.sms_log (tenant_id, id),
    -- fail closed: a message can only be recorded as sent together with the provider's reference
    CONSTRAINT delivery_sent_needs_ref CHECK (status <> 'sent' OR (provider_ref IS NOT NULL AND btrim(provider_ref) <> ''))
);
CREATE INDEX delivery_due_idx ON patient_engagement.notification_delivery (tenant_id, next_attempt_at) WHERE status = 'queued';

SELECT platform.enable_tenant_rls('patient_engagement.notification_delivery');
GRANT SELECT, INSERT, UPDATE ON patient_engagement.notification_delivery TO opes_app;

-- The dispatch log mirrors the delivery outcome: only the status column may change, and only forward.
GRANT UPDATE (status) ON patient_engagement.sms_log TO opes_app;
CREATE FUNCTION patient_engagement.sms_log_status_forward_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status = OLD.status THEN RETURN NEW; END IF;
    IF (OLD.status, NEW.status) IN (('queued', 'sent'), ('queued', 'failed'), ('sent', 'delivered'), ('sent', 'failed')) THEN RETURN NEW; END IF;
    RAISE EXCEPTION 'sms_log status cannot move from % to %', OLD.status, NEW.status;
END $$;
CREATE TRIGGER sms_log_status_forward_only BEFORE UPDATE ON patient_engagement.sms_log FOR EACH ROW EXECUTE FUNCTION patient_engagement.sms_log_status_forward_only();
