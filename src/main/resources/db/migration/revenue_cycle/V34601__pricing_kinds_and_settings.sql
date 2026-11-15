-- Pricing configuration (D801-D809). Adds the missing priced kinds (package/forfait in the catalogue; imaging and package tariff categories) and a per-tenant
-- pricing_settings row (currency display, default tax rate and label). NOTHING is seeded: a tenant with no row has no configured display/tax (reads as null).
ALTER TABLE revenue_cycle.catalogue_item DROP CONSTRAINT catalogue_item_kind_check;
ALTER TABLE revenue_cycle.catalogue_item ADD CONSTRAINT catalogue_item_kind_check CHECK (kind IN ('medication', 'lab_test', 'imaging', 'service', 'bed', 'package'));
ALTER TABLE revenue_cycle.tariff_price DROP CONSTRAINT tariff_price_category_check;
ALTER TABLE revenue_cycle.tariff_price ADD CONSTRAINT tariff_price_category_check CHECK (category IN ('consultation', 'laboratory', 'pharmacy', 'inpatient_bed', 'procedure', 'imaging', 'package'));

CREATE TABLE revenue_cycle.pricing_settings (
    tenant_id           varchar(64) PRIMARY KEY REFERENCES platform.tenants (tenant_id),
    currency_code       varchar(8),
    currency_symbol     varchar(8),
    currency_decimals   smallint CHECK (currency_decimals IS NULL OR currency_decimals BETWEEN 0 AND 4),
    tax_label           varchar(40),
    default_tax_rate_bp integer CHECK (default_tax_rate_bp IS NULL OR default_tax_rate_bp BETWEEN 0 AND 10000),   -- basis points: 100 = 1 %
    updated_at          timestamptz NOT NULL,
    updated_by          varchar(120) NOT NULL,
    version             bigint NOT NULL DEFAULT 1
);
SELECT platform.enable_tenant_rls('revenue_cycle.pricing_settings');
GRANT SELECT, INSERT, UPDATE ON revenue_cycle.pricing_settings TO opes_app;
