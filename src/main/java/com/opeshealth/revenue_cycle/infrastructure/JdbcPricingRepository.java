package com.opeshealth.revenue_cycle.infrastructure;

import com.opeshealth.revenue_cycle.application.PricingRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcPricingRepository implements PricingRepository {
    private final JdbcTemplate jdbc;

    public JdbcPricingRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Long lng(java.sql.ResultSet rs, String c) throws java.sql.SQLException { long v = rs.getLong(c); return rs.wasNull() ? null : v; }

    @Override
    public List<PricedItem> catalogueWithPrices(String t) {
        return jdbc.query("select c.kind, c.code, c.name, c.tariff_code, c.active, p.category, p.standard_price_xaf, p.subsidized_price_xaf, p.cnps_co_pay_pct, p.is_tax_exempt, p.ledger_account_code, p.ledger_account_name "
                + "from revenue_cycle.catalogue_item c left join revenue_cycle.tariff_price p on p.tenant_id = c.tenant_id and lower(p.minsante_tariff_code) = lower(c.tariff_code) and p.retired_at is null "
                + "where c.tenant_id = ? and c.active order by c.kind, lower(c.code)",
                (rs, i) -> new PricedItem(rs.getString("kind"), rs.getString("code"), rs.getString("name"), rs.getString("tariff_code"), rs.getBoolean("active"), rs.getString("category"), lng(rs, "standard_price_xaf"),
                        lng(rs, "subsidized_price_xaf"), rs.getObject("cnps_co_pay_pct") == null ? null : rs.getInt("cnps_co_pay_pct"), rs.getObject("is_tax_exempt") == null ? null : rs.getBoolean("is_tax_exempt"),
                        rs.getString("ledger_account_code"), rs.getString("ledger_account_name")), t);
    }

    @Override
    public List<LooseTariff> looseTariffs(String t) {
        return jdbc.query("select p.minsante_tariff_code, p.name, p.category, p.standard_price_xaf, p.subsidized_price_xaf, p.cnps_co_pay_pct, p.is_tax_exempt, p.ledger_account_code, p.ledger_account_name "
                + "from revenue_cycle.tariff_price p where p.tenant_id = ? and p.retired_at is null and not exists (select 1 from revenue_cycle.catalogue_item c where c.tenant_id = p.tenant_id and c.active and lower(c.tariff_code) = lower(p.minsante_tariff_code)) "
                + "order by p.category, lower(p.minsante_tariff_code)",
                (rs, i) -> new LooseTariff(rs.getString(1), rs.getString(2), rs.getString(3), rs.getLong(4), rs.getLong(5), rs.getInt(6), rs.getBoolean(7), rs.getString(8), rs.getString(9)), t);
    }

    @Override
    public List<UnpricedLines> unpricedInvoiceLines(String t) {
        return jdbc.query("select l.category, count(*) from revenue_cycle.invoice_line l join revenue_cycle.invoice i on i.tenant_id = l.tenant_id and i.id = l.invoice_id "
                + "where l.tenant_id = ? and l.unpriced and i.status <> 'void' group by l.category order by l.category", (rs, n) -> new UnpricedLines(rs.getString(1), rs.getLong(2)), t);
    }

    @Override
    public Optional<Settings> settings(String t) {
        return jdbc.query("select currency_code, currency_symbol, currency_decimals, tax_label, default_tax_rate_bp, updated_at, updated_by, version from revenue_cycle.pricing_settings where tenant_id = ?",
                (rs, i) -> new Settings(rs.getString(1), rs.getString(2), rs.getObject(3) == null ? null : rs.getInt(3), rs.getString(4), rs.getObject(5) == null ? null : rs.getInt(5), rs.getTimestamp(6).toInstant().toString(), rs.getString(7), rs.getLong(8)), t)
                .stream().findFirst();
    }

    @Override
    public void saveSettings(String t, Settings s, Instant at, String actor) {
        jdbc.update("insert into revenue_cycle.pricing_settings (tenant_id, currency_code, currency_symbol, currency_decimals, tax_label, default_tax_rate_bp, updated_at, updated_by, version) values (?,?,?,?,?,?,?,?,1) "
                + "on conflict (tenant_id) do update set currency_code = excluded.currency_code, currency_symbol = excluded.currency_symbol, currency_decimals = excluded.currency_decimals, tax_label = excluded.tax_label, "
                + "default_tax_rate_bp = excluded.default_tax_rate_bp, updated_at = excluded.updated_at, updated_by = excluded.updated_by, version = revenue_cycle.pricing_settings.version + 1",
                t, s.currencyCode(), s.currencySymbol(), s.currencyDecimals(), s.taxLabel(), s.defaultTaxRateBp(), Timestamp.from(at), actor);
    }
}
