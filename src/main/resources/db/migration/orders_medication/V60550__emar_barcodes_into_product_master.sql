-- Integration (mobile wave 1): one product master. eMAR's barcode table (emar_product_barcode, V60450: barcode -> drug code, lot, expiry) and the
-- pharmacy product master (product_identifier, V60490: barcode / ATC / SNOMED -> facility stock item) overlap. eMAR now resolves a scan through
-- product_identifier first (stock item -> its ATC/SNOMED codes = drug codes) and falls back to emar_product_barcode.
-- This forward migration copies every eMAR barcode into the product master where exactly ONE stock item of a facility carries that drug code
-- (kind atc/snomed). Ambiguous or unmatched rows are left where they are (still served by the fallback). Nothing is deleted or updated.
-- Follow-up (not in this pass): once every emar_product_barcode row has a product_identifier twin and lot/expiry live on the product master,
-- point the eMAR barcode admin endpoints at product_identifier and retire emar_product_barcode in a later, separately reviewed migration.
WITH item_codes AS (
    SELECT tenant_id, facility_id, min(item_name) AS item_name, upper(value) AS code, count(DISTINCT lower(item_name)) AS items
    FROM orders_medication.product_identifier
    WHERE kind IN ('atc', 'snomed')
    GROUP BY tenant_id, facility_id, upper(value)
)
INSERT INTO orders_medication.product_identifier (tenant_id, id, facility_id, item_name, kind, value, created_by, created_at)
SELECT b.tenant_id, 'emarbc-' || md5(b.id || '|' || c.facility_id), c.facility_id, c.item_name, 'barcode', b.barcode, 'migration:V60550', b.created_at
FROM orders_medication.emar_product_barcode b
JOIN item_codes c ON c.tenant_id = b.tenant_id AND c.code = upper(b.drug_code) AND c.items = 1
WHERE length(b.barcode) <= 64
  AND NOT EXISTS (SELECT 1 FROM orders_medication.product_identifier p
                  WHERE p.tenant_id = b.tenant_id AND p.facility_id = c.facility_id AND p.kind = 'barcode' AND p.value = b.barcode)
ON CONFLICT DO NOTHING;
