package com.opeshealth.revenue_cycle.infrastructure;

import com.opeshealth.revenue_cycle.application.TariffRepository;
import com.opeshealth.revenue_cycle.domain.Tariffs.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

public class JdbcTariffRepository implements TariffRepository {
    private final JdbcTemplate jdbc;

    public JdbcTariffRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static final ObjectMapper JSON = new ObjectMapper();

    private static Timestamp ts(Instant i) { return Timestamp.from(i); }

    private <T> Page<T> page(StringBuilder sql, List<Object> args, String col, String cursor, int limit, RowMapper<T> m, Function<T, String> id, Function<T, Instant> at) {
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (").append(col).append(", id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by ").append(col).append(" desc, id desc limit ?");
        args.add(limit + 1);
        List<T> rows = new ArrayList<>(jdbc.query(sql.toString(), m, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            T last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((at.apply(last) + "|" + id.apply(last)).getBytes());
        }
        return new Page<>(rows, next);
    }

    @Override
    public long nextSequence(String t, String name, int year, long start) {
        Long used = jdbc.queryForObject("insert into revenue_cycle.sequence_counter (tenant_id, facility_id, name, year, next_value) values (?,'',?,?,?) "
                + "on conflict (tenant_id, facility_id, name, year) do update set next_value = revenue_cycle.sequence_counter.next_value + 1 returning next_value - 1", Long.class, t, name, year, start + 1);
        return used;
    }

    @Override
    public void ensureSequenceAtLeast(String t, String name, int year, long nextValue) {
        jdbc.update("insert into revenue_cycle.sequence_counter (tenant_id, facility_id, name, year, next_value) values (?,'',?,?,?) "
                + "on conflict (tenant_id, facility_id, name, year) do update set next_value = greatest(revenue_cycle.sequence_counter.next_value, excluded.next_value)", t, name, year, nextValue);
    }

    @Override
    public boolean voucherNumberTaken(String t, String voucher) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from revenue_cycle.accounting_journal_entry where tenant_id = ? and voucher_number = ?)", Boolean.class, t, voucher));
    }

    // ---- tariffs ---------------------------------------------------------------------------------------------------------
    private static final String TAR = "id, category, minsante_tariff_code, name, standard_price_xaf, cnps_co_pay_pct, subsidized_price_xaf, ledger_account_code, ledger_account_name, is_tax_exempt, last_modified_at, last_modified_by_actor, version, approval_id, retired_at";

    private static TariffPrice tariff(ResultSet rs, int n) throws SQLException {
        return new TariffPrice(rs.getString("id"), Category.fromDb(rs.getString("category")), rs.getString("minsante_tariff_code"), rs.getString("name"), rs.getLong("standard_price_xaf"), rs.getInt("cnps_co_pay_pct"),
                rs.getLong("subsidized_price_xaf"), rs.getString("ledger_account_code"), rs.getString("ledger_account_name"), rs.getBoolean("is_tax_exempt"), rs.getTimestamp("last_modified_at").toInstant(),
                rs.getString("last_modified_by_actor"), rs.getLong("version"), rs.getString("approval_id"), rs.getTimestamp("retired_at") == null ? null : rs.getTimestamp("retired_at").toInstant());
    }

    @Override
    public boolean tariffCodeExists(String t, String code) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from revenue_cycle.tariff_price where tenant_id = ? and minsante_tariff_code = ?)", Boolean.class, t, code));
    }

    @Override
    public void insertTariff(String t, TariffPrice p) {
        jdbc.update("insert into revenue_cycle.tariff_price (tenant_id, id, category, minsante_tariff_code, name, standard_price_xaf, cnps_co_pay_pct, subsidized_price_xaf, ledger_account_code, ledger_account_name, is_tax_exempt, last_modified_at, last_modified_by_actor, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, p.id(), p.category().db(), p.tariffCode(), p.name(), p.standardPriceXaf(), p.cnpsCoPayPct(), p.subsidizedPriceXaf(), p.ledgerAccountCode(), p.ledgerAccountName(), p.taxExempt(), ts(p.lastModifiedAt()), p.lastModifiedByActor(), p.version());
    }

    @Override
    public Optional<TariffPrice> findTariff(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + TAR + " from revenue_cycle.tariff_price where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcTariffRepository::tariff, t, id).stream().findFirst();
    }

    @Override
    public Optional<TariffPrice> findTariffByCodeOrName(String t, String ref) {
        if (ref == null || ref.isBlank()) return Optional.empty();
        return jdbc.query("select " + TAR + " from revenue_cycle.tariff_price where tenant_id = ? and retired_at is null and (lower(minsante_tariff_code) = lower(?) or lower(name) = lower(?)) order by (lower(minsante_tariff_code) = lower(?)) desc, id limit 1",
                JdbcTariffRepository::tariff, t, ref.trim(), ref.trim(), ref.trim()).stream().findFirst();
    }

    @Override
    public Optional<TariffPrice> findTariffByCode(String t, String code, boolean forUpdate) {
        if (code == null || code.isBlank()) return Optional.empty();
        return jdbc.query("select " + TAR + " from revenue_cycle.tariff_price where tenant_id = ? and lower(minsante_tariff_code) = lower(?)" + (forUpdate ? " for update" : ""), JdbcTariffRepository::tariff, t, code.trim()).stream().findFirst();
    }

    // ---- maker-checker -------------------------------------------------------------------------------------------------
    private static final String CHG = "id, op, tariff_id, tariff_code, base_version, proposed::text as proposed, status, maker, made_at, checker, decided_at, decision_note, applied_ref";

    private static TariffChange change(ResultSet rs, int n) throws SQLException {
        long bv = rs.getLong("base_version");
        Long base = rs.wasNull() ? null : bv;
        Timestamp d = rs.getTimestamp("decided_at");
        try {
            return new TariffChange(rs.getString("id"), rs.getString("op"), rs.getString("tariff_id"), rs.getString("tariff_code"), base, JSON.readValue(rs.getString("proposed"), new TypeReference<java.util.Map<String, Object>>() {}),
                    rs.getString("status"), rs.getString("maker"), rs.getTimestamp("made_at").toInstant(), rs.getString("checker"), d == null ? null : d.toInstant(), rs.getString("decision_note"), rs.getString("applied_ref"));
        } catch (java.io.IOException e) { throw new SQLException(e); }
    }

    @Override
    public void insertChange(String t, TariffChange c) {
        try {
            jdbc.update("insert into revenue_cycle.tariff_change (tenant_id, id, op, tariff_id, tariff_code, base_version, proposed, status, maker, made_at) values (?,?,?,?,?,?,?::jsonb,'draft',?,?)",
                    t, c.id(), c.op(), c.tariffId(), c.tariffCode(), c.baseVersion(), JSON.writeValueAsString(c.proposed()), c.maker(), ts(c.madeAt()));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    @Override
    public Optional<TariffChange> findChange(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + CHG + " from revenue_cycle.tariff_change where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcTariffRepository::change, t, id).stream().findFirst();
    }

    @Override
    public Page<TariffChange> changes(String t, String status, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + CHG + " from revenue_cycle.tariff_change where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status); }
        return page(sql, args, "made_at", cursor, limit, JdbcTariffRepository::change, TariffChange::id, TariffChange::madeAt);
    }

    @Override
    public boolean draftExists(String t, TariffChange c) {
        try {
            return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from revenue_cycle.tariff_change where tenant_id = ? and status = 'draft' and op = ? and lower(tariff_code) = lower(?) and proposed = ?::jsonb and base_version is not distinct from ?)",
                    Boolean.class, t, c.op(), c.tariffCode(), JSON.writeValueAsString(c.proposed()), c.baseVersion()));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    @Override
    public boolean decideChange(String t, String id, String status, String checker, Instant at, String note, String appliedRef) {
        return jdbc.update("update revenue_cycle.tariff_change set status = ?, checker = ?, decided_at = ?, decision_note = ?, applied_ref = ? where tenant_id = ? and id = ? and status = 'draft'",
                status, checker, ts(at), note, appliedRef, t, id) == 1;
    }

    @Override
    public void insertApprovedTariff(String t, TariffPrice p, String approvalId) {
        insertTariff(t, p);
        jdbc.update("update revenue_cycle.tariff_price set approval_id = ? where tenant_id = ? and id = ?", approvalId, t, p.id());
    }

    @Override
    public boolean saveApprovedTariff(String t, TariffPrice before, TariffPrice a, String approvalId) {
        if (!saveTariff(t, before, a)) return false;
        jdbc.update("update revenue_cycle.tariff_price set approval_id = ? where tenant_id = ? and id = ?", approvalId, t, a.id());
        return true;
    }

    @Override
    public boolean retireTariff(String t, String id, Instant at, String approvalId) {
        return jdbc.update("update revenue_cycle.tariff_price set retired_at = ?, approval_id = ?, version = version + 1 where tenant_id = ? and id = ? and retired_at is null", ts(at), approvalId, t, id) == 1;
    }

    @Override
    public String approvalOf(String t, String tariffId) {
        return jdbc.query("select approval_id from revenue_cycle.tariff_price where tenant_id = ? and id = ?", (rs, n) -> rs.getString(1), t, tariffId).stream().findFirst().orElse(null);
    }

    @Override
    public boolean saveTariff(String t, TariffPrice before, TariffPrice a) {
        return jdbc.update("update revenue_cycle.tariff_price set name = ?, standard_price_xaf = ?, cnps_co_pay_pct = ?, subsidized_price_xaf = ?, ledger_account_code = ?, ledger_account_name = ?, is_tax_exempt = ?, last_modified_at = ?, last_modified_by_actor = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                a.name(), a.standardPriceXaf(), a.cnpsCoPayPct(), a.subsidizedPriceXaf(), a.ledgerAccountCode(), a.ledgerAccountName(), a.taxExempt(), ts(a.lastModifiedAt()), a.lastModifiedByActor(), a.version(), t, a.id(), before.version()) == 1;
    }

    @Override
    public Page<TariffPrice> tariffs(String t, Category category, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + TAR + " from revenue_cycle.tariff_price where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (category != null) { sql.append(" and category = ?"); args.add(category.db()); }
        return page(sql, args, "last_modified_at", cursor, limit, JdbcTariffRepository::tariff, TariffPrice::id, TariffPrice::lastModifiedAt);
    }

    // ---- journal ---------------------------------------------------------------------------------------------------------
    private static final String JNL = "id, entry_date, voucher_number, transaction_type, account_debit_code, account_debit_name, account_credit_code, account_credit_name, amount_xaf, reference_id, description, recorded_by_actor";

    private static JournalEntry entry(ResultSet rs, int n) throws SQLException {
        return new JournalEntry(rs.getString("id"), rs.getTimestamp("entry_date").toInstant(), rs.getString("voucher_number"), TransactionType.fromDb(rs.getString("transaction_type")), rs.getString("account_debit_code"),
                rs.getString("account_debit_name"), rs.getString("account_credit_code"), rs.getString("account_credit_name"), rs.getLong("amount_xaf"), rs.getString("reference_id"), rs.getString("description"), rs.getString("recorded_by_actor"));
    }

    @Override
    public void insertEntry(String t, JournalEntry e) {
        jdbc.update("insert into revenue_cycle.accounting_journal_entry (tenant_id, id, entry_date, voucher_number, transaction_type, account_debit_code, account_debit_name, account_credit_code, account_credit_name, amount_xaf, reference_id, description, recorded_by_actor) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, e.id(), ts(e.entryDate()), e.voucherNumber(), e.type().db(), e.debitCode().trim(), e.debitName(), e.creditCode().trim(), e.creditName(), e.amountXaf(), e.referenceId(), e.description(), e.recordedByActor());
    }

    @Override
    public Optional<JournalEntry> findEntry(String t, String id) {
        return jdbc.query("select " + JNL + " from revenue_cycle.accounting_journal_entry where tenant_id = ? and id = ?", JdbcTariffRepository::entry, t, id).stream().findFirst();
    }

    @Override
    public Page<JournalEntry> entries(String t, TransactionType type, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + JNL + " from revenue_cycle.accounting_journal_entry where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (type != null) { sql.append(" and transaction_type = ?"); args.add(type.db()); }
        return page(sql, args, "entry_date", cursor, limit, JdbcTariffRepository::entry, JournalEntry::id, JournalEntry::entryDate);
    }
}
