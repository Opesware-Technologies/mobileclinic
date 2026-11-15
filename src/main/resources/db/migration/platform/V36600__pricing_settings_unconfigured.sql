-- W5 commercial configuration policy (D1075): no price band, cycle discount or trial length may be a seeded business constant. V1791 seeded a price band of
-- 5000..55000 XAF and a 3 month trial. From here an absent value is NULL = UNCONFIGURED (surfaced by the pricing settings read, the invoice preview and readiness).
-- Values a platform admin already set (updated_by is written by cp_set_pricing) are NOT touched; only the untouched seed is cleared.
ALTER TABLE platform.cp_pricing_settings ALTER COLUMN min_monthly_fee_xaf DROP DEFAULT;
ALTER TABLE platform.cp_pricing_settings ALTER COLUMN min_monthly_fee_xaf DROP NOT NULL;
ALTER TABLE platform.cp_pricing_settings ALTER COLUMN max_monthly_fee_xaf DROP NOT NULL;
ALTER TABLE platform.cp_pricing_settings ALTER COLUMN quarterly_discount_pct DROP NOT NULL;
ALTER TABLE platform.cp_pricing_settings ALTER COLUMN quarterly_discount_pct DROP DEFAULT;
ALTER TABLE platform.cp_pricing_settings ALTER COLUMN annual_discount_pct DROP NOT NULL;
ALTER TABLE platform.cp_pricing_settings ALTER COLUMN annual_discount_pct DROP DEFAULT;
ALTER TABLE platform.cp_pricing_settings ALTER COLUMN trial_months DROP NOT NULL;
ALTER TABLE platform.cp_pricing_settings ALTER COLUMN trial_months DROP DEFAULT;
ALTER TABLE platform.cp_pricing_settings ADD CONSTRAINT cp_pricing_band_pair CHECK ((min_monthly_fee_xaf IS NULL) = (max_monthly_fee_xaf IS NULL));
UPDATE platform.cp_pricing_settings SET min_monthly_fee_xaf = NULL, max_monthly_fee_xaf = NULL, quarterly_discount_pct = NULL, annual_discount_pct = NULL, trial_months = NULL
 WHERE updated_by IS NULL;
