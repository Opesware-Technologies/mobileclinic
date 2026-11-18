-- Review fix (PR #235): cp_subscription_payment.hospital_name was varchar(160) but platform.tenants.display_name (and ControlPlaneService) allow 200, so recording a payment for a
-- tenant named 161-200 characters failed. Widen to match; no data change.
ALTER TABLE platform.cp_subscription_payment ALTER COLUMN hospital_name TYPE varchar(200);
