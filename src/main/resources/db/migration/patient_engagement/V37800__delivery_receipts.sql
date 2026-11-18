-- Module 92 (D1480-D1483): provider delivery receipts. A dispatch can move sent -> delivered (or sent -> failed) ONLY through a receipt that carries the provider reference
-- recorded when it was sent. The engine itself still never writes 'delivered' (D441). No policy numbers here.
ALTER TABLE patient_engagement.notification_delivery DROP CONSTRAINT notification_delivery_status_check;
ALTER TABLE patient_engagement.notification_delivery ADD CONSTRAINT notification_delivery_status_check CHECK (status IN ('queued', 'sent', 'failed', 'delivered'));
ALTER TABLE patient_engagement.notification_delivery ADD COLUMN receipt_at timestamptz;
ALTER TABLE patient_engagement.notification_delivery ADD COLUMN receipt_by varchar(120);
-- fail closed: 'delivered' needs the provider reference and the receipt time and actor
ALTER TABLE patient_engagement.notification_delivery ADD CONSTRAINT delivery_delivered_needs_receipt CHECK (status <> 'delivered' OR (provider_ref IS NOT NULL AND receipt_at IS NOT NULL AND receipt_by IS NOT NULL));
