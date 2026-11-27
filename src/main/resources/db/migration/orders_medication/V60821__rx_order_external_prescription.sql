-- Pharmacy audit (section 6, standalone pharmacy): a pharmacist enters a prescription written OUTSIDE the facility (paper prescription).
-- It is a prescription order with origin 'external': no consultation (encounter_id = 'external:' + order id), the prescriber is named as written
-- (name, optional licence in prescriber_licence_number, facility, date) and the patient is either a registered patient or a walk-in named on the
-- prescription (patient_id = 'walk-in:' + order id, which never names a patient record). It starts 'ordered' and goes through the normal
-- pharmacist verification -> dispensing flow. All columns are optional for the existing origins; nothing existing changes.
ALTER TABLE orders_medication.rx_order
    ADD COLUMN external_prescriber_name     varchar(200),
    ADD COLUMN external_prescriber_facility varchar(200),
    ADD COLUMN external_prescription_date   date,
    ADD COLUMN walk_in_name                 varchar(200);

-- The origin CHECKs were created inline (auto-named): they are found by their definition and recreated with the new origin.
DO $$
DECLARE c record;
BEGIN
    FOR c IN SELECT conname FROM pg_constraint
             WHERE contype = 'c' AND conrelid = 'orders_medication.rx_order'::regclass AND pg_get_constraintdef(oid) LIKE '%origin%'
               AND (pg_get_constraintdef(oid) LIKE '%legacy_prescriptions%' OR pg_get_constraintdef(oid) LIKE '%verified_by%' OR pg_get_constraintdef(oid) LIKE '%legacy_ref%')
    LOOP
        EXECUTE format('ALTER TABLE orders_medication.rx_order DROP CONSTRAINT %I', c.conname);
    END LOOP;
END $$;
ALTER TABLE orders_medication.rx_order
    ADD CONSTRAINT rx_order_origin_ck CHECK (origin IN ('native', 'legacy_prescriptions', 'legacy_medication_orders', 'external')),
    ADD CONSTRAINT rx_order_verified_ck CHECK (origin NOT IN ('native', 'external') OR state NOT IN ('pharmacist_verified', 'partially_dispensed', 'dispensed') OR (verified_by IS NOT NULL AND verified_at IS NOT NULL)),
    ADD CONSTRAINT rx_order_legacy_ck CHECK (origin IN ('native', 'external') OR (legacy_ref IS NOT NULL AND migrated_at IS NOT NULL AND state = 'dispensed')),
    ADD CONSTRAINT rx_order_external_ck CHECK (origin <> 'external' OR (btrim(coalesce(external_prescriber_name, '')) <> '' AND external_prescription_date IS NOT NULL
        AND encounter_id = 'external:' || id AND (walk_in_name IS NULL) = (patient_id NOT LIKE 'walk-in:%')));
