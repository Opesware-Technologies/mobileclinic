-- Provider delivery receipts (SMS gateway reports, WhatsApp statuses). 'delivered' is reachable ONLY through a receipt for a dispatch that is already 'sent' (forward-only trigger
-- on sms_log already allows sent -> delivered). One row per accepted receipt event (replay-safe).
ALTER TABLE patient_engagement.notification_delivery DROP CONSTRAINT IF EXISTS notification_delivery_status_check;
ALTER TABLE patient_engagement.notification_delivery ADD CONSTRAINT notification_delivery_status_check CHECK (status IN ('queued', 'sent', 'delivered', 'failed'));
ALTER TABLE patient_engagement.notification_delivery DROP CONSTRAINT IF EXISTS delivery_sent_needs_ref;
ALTER TABLE patient_engagement.notification_delivery ADD CONSTRAINT delivery_sent_needs_ref CHECK (status NOT IN ('sent', 'delivered') OR (provider_ref IS NOT NULL AND btrim(provider_ref) <> ''));
-- Module 92 seam (PR #230 adds the same columns at a lower version; IF NOT EXISTS keeps both orders valid). The receipt writer always sets them.
ALTER TABLE patient_engagement.notification_delivery ADD COLUMN IF NOT EXISTS receipt_at timestamptz;
ALTER TABLE patient_engagement.notification_delivery ADD COLUMN IF NOT EXISTS receipt_by varchar(120);
CREATE INDEX IF NOT EXISTS delivery_provider_ref_idx ON patient_engagement.notification_delivery (tenant_id, provider_ref) WHERE provider_ref IS NOT NULL;

CREATE TABLE patient_engagement.delivery_receipt (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    event_key    varchar(200) NOT NULL,
    provider_ref varchar(200) NOT NULL,
    status       varchar(10)  NOT NULL CHECK (status IN ('sent', 'delivered', 'failed')),
    received_at  timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, event_key)
);
CREATE INDEX delivery_receipt_ref_idx ON patient_engagement.delivery_receipt (tenant_id, provider_ref, received_at);
SELECT platform.enable_tenant_rls('patient_engagement.delivery_receipt');
GRANT SELECT, INSERT ON patient_engagement.delivery_receipt TO opes_app;   -- append-only
