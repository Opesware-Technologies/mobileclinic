package com.opeshealth.revenue_cycle.infrastructure;

import tools.jackson.databind.json.JsonMapper;
import com.opeshealth.revenue_cycle.application.GeneralLedgerService.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;

/** JdbcTemplate adapter for the general ledger; every query is tenant-first (RLS is forced as well). Keyset pagination on (created/made time, id). */
public class JdbcGeneralLedgerRepository implements Repository {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final JdbcTemplate jdbc;

    public JdbcGeneralLedgerRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override public boolean accountCodeExists(String t, String code) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM revenue_cycle.gl_account WHERE tenant_id = ? AND code = ?)", Boolean.class, t, code));
    }

    @Override public void insertAccount(String t, Account a) {
        jdbc.update("INSERT INTO revenue_cycle.gl_account (tenant_id, id, code, name, account_type, created_by, created_at) VALUES (?,?,?,?,?,?,?)",
                t, a.id(), a.code(), a.name(), a.accountType(), a.createdBy(), Timestamp.from(a.createdAt()));
    }

    @Override public java.util.Optional<Account> findAccount(String t, String id) {
        return jdbc.query("SELECT id, code, name, account_type, created_by, created_at FROM revenue_cycle.gl_account WHERE tenant_id = ? AND id = ?",
                (rs, i) -> new Account(rs.getString("id"), rs.getString("code"), rs.getString("name"), rs.getString("account_type"), rs.getString("created_by"), rs.getTimestamp("created_at").toInstant()), t, id).stream().findFirst();
    }

    @Override public Page<Account> accounts(String t, String cursor, int limit) {
        String after = cursor == null ? "" : cursor;
        List<Account> rows = jdbc.query("SELECT id, code, name, account_type, created_by, created_at FROM revenue_cycle.gl_account WHERE tenant_id = ? AND code > ? ORDER BY code LIMIT ?",
                (rs, i) -> new Account(rs.getString("id"), rs.getString("code"), rs.getString("name"), rs.getString("account_type"), rs.getString("created_by"), rs.getTimestamp("created_at").toInstant()), t, after, limit + 1);
        boolean more = rows.size() > limit;
        List<Account> items = more ? rows.subList(0, limit) : rows;
        return new Page<>(items, more ? items.get(items.size() - 1).code() : null);
    }

    @Override public Set<String> existingCodes(String t, Set<String> codes) {
        Set<String> found = new HashSet<>();
        for (String c : codes) if (accountCodeExists(t, c)) found.add(c);
        return found;
    }

    @Override public void insertEntry(String t, Entry e) {
        jdbc.update("INSERT INTO revenue_cycle.gl_entry (tenant_id, id, entry_date, description, lines, status, maker, made_at) VALUES (?,?,?,?,?::jsonb,'draft',?,?)",
                t, e.id(), java.sql.Date.valueOf(e.entryDate()), e.description(), linesJson(e.lines()), e.maker(), Timestamp.from(e.madeAt()));
    }

    @Override public Optional<Entry> findEntry(String t, String id, boolean lock) {
        return jdbc.query("SELECT * FROM revenue_cycle.gl_entry WHERE tenant_id = ? AND id = ?" + (lock ? " FOR UPDATE" : ""), (rs, i) -> map(rs), t, id).stream().findFirst();
    }

    @Override public void decide(String t, String id, String status, String checker, Instant at, String note) {
        jdbc.update("UPDATE revenue_cycle.gl_entry SET status = ?, checker = ?, decided_at = ?, decision_note = ?, applied_ref = ? WHERE tenant_id = ? AND id = ?",
                status, checker, Timestamp.from(at), note, "approved".equals(status) ? id : null, t, id);
    }

    @Override public Page<Entry> entries(String t, String status, String cursor, int limit) {
        Instant ts = null;
        String curId = null;
        if (cursor != null) {
            int bar = cursor.indexOf('|');
            if (bar < 0) throw new com.opeshealth.revenue_cycle.application.RevenueException(com.opeshealth.revenue_cycle.application.RevenueException.Kind.INVALID, "invalid cursor");
            try { ts = Instant.parse(cursor.substring(0, bar)); } catch (java.time.format.DateTimeParseException ex) { throw new com.opeshealth.revenue_cycle.application.RevenueException(com.opeshealth.revenue_cycle.application.RevenueException.Kind.INVALID, "invalid cursor"); }
            curId = cursor.substring(bar + 1);
        }
        StringBuilder sql = new StringBuilder("SELECT * FROM revenue_cycle.gl_entry WHERE tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" AND status = ?"); args.add(status); }
        if (ts != null) { sql.append(" AND (made_at, id) < (?, ?)"); args.add(Timestamp.from(ts)); args.add(curId); }
        sql.append(" ORDER BY made_at DESC, id DESC LIMIT ?");
        args.add(limit + 1);
        List<Entry> rows = jdbc.query(sql.toString(), (rs, i) -> map(rs), args.toArray());
        boolean more = rows.size() > limit;
        List<Entry> items = more ? rows.subList(0, limit) : rows;
        Entry last = items.isEmpty() ? null : items.get(items.size() - 1);
        return new Page<>(items, more && last != null ? last.madeAt() + "|" + last.id() : null);
    }

    private static String linesJson(List<Line> lines) {
        return JSON.writeValueAsString(lines);
    }

    private static Entry map(ResultSet rs) throws SQLException {
        List<Line> lines = new ArrayList<>();
        for (var n : JSON.readTree(rs.getString("lines"))) lines.add(new Line(n.get("accountCode").asText(), n.get("side").asText(), n.get("amount").asLong()));
        Timestamp decided = rs.getTimestamp("decided_at");
        return new Entry(rs.getString("id"), rs.getDate("entry_date").toLocalDate(), rs.getString("description"), lines, rs.getString("status"), rs.getString("maker"),
                rs.getTimestamp("made_at").toInstant(), rs.getString("checker"), decided == null ? null : decided.toInstant(), rs.getString("decision_note"));
    }
}
