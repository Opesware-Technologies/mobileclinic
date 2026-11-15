package com.opeshealth.revenue_cycle.infrastructure;

import com.opeshealth.revenue_cycle.application.GatewayRepository;
import com.opeshealth.revenue_cycle.domain.Gateways.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcGatewayRepository implements GatewayRepository {
    private static final String COLS = "id, provider, environment, api_endpoint, merchant_code, callback_webhook_url, scopes, active, disbursement_enabled, primary_key_ref, secondary_key_ref, last_ping_status, last_ping_at, created_by_actor, created_at, updated_at, version";
    private static final String LCOLS = "seq, id, provider, scope, endpoint, http_status, phone_masked, amount_xaf, reference, transaction_status, response_snippet, recorded_by_actor, created_at";
    private final JdbcTemplate jdbc;

    public JdbcGatewayRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Gateway gateway(ResultSet rs, int n) throws SQLException {
        Timestamp ping = rs.getTimestamp("last_ping_at");
        String[] scopes = (String[]) rs.getArray("scopes").getArray();
        return new Gateway(rs.getString("id"), rs.getString("provider"), rs.getString("environment"), rs.getString("api_endpoint"), rs.getString("merchant_code"), rs.getString("callback_webhook_url"), List.of(scopes),
                rs.getBoolean("active"), rs.getBoolean("disbursement_enabled"), rs.getString("primary_key_ref"), rs.getString("secondary_key_ref"), rs.getString("last_ping_status"), ping == null ? null : ping.toInstant(),
                rs.getString("created_by_actor"), rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    private static Log log(ResultSet rs, int n) throws SQLException {
        return new Log(rs.getLong("seq"), rs.getString("id"), rs.getString("provider"), rs.getString("scope"), rs.getString("endpoint"), rs.getInt("http_status"), rs.getString("phone_masked"), rs.getLong("amount_xaf"),
                rs.getString("reference"), rs.getString("transaction_status"), rs.getString("response_snippet"), rs.getString("recorded_by_actor"), rs.getTimestamp("created_at").toInstant());
    }

    @Override
    public void insert(String t, Gateway g) {
        jdbc.update("insert into revenue_cycle.payment_gateway (tenant_id, " + COLS + ") values (?,?,?,?,?,?,?,?::text[],?,?,?,?,?,?,?,?,?,?)", t, g.id(), g.provider(), g.environment(), g.apiEndpoint(), g.merchantCode(), g.callbackWebhookUrl(),
                "{" + String.join(",", g.scopes()) + "}", g.active(), g.disbursementEnabled(), g.primaryKeyRef(), g.secondaryKeyRef(), g.lastPingStatus(), g.lastPingAt() == null ? null : Timestamp.from(g.lastPingAt()), g.createdByActor(),
                Timestamp.from(g.createdAt()), Timestamp.from(g.updatedAt()), g.version());
    }

    @Override
    public Optional<Gateway> find(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + COLS + " from revenue_cycle.payment_gateway where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcGatewayRepository::gateway, t, id).stream().findFirst();
    }

    @Override
    public Optional<Gateway> findByProviderEnvironment(String t, String provider, String environment) {
        return jdbc.query("select " + COLS + " from revenue_cycle.payment_gateway where tenant_id = ? and provider = ? and environment = ?", JdbcGatewayRepository::gateway, t, provider, environment).stream().findFirst();
    }

    @Override
    public boolean save(String t, Gateway before, Gateway a) {
        return jdbc.update("update revenue_cycle.payment_gateway set environment = ?, api_endpoint = ?, merchant_code = ?, callback_webhook_url = ?, scopes = ?::text[], active = ?, disbursement_enabled = ?, primary_key_ref = ?, secondary_key_ref = ?, "
                + "last_ping_status = ?, last_ping_at = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?", a.environment(), a.apiEndpoint(), a.merchantCode(), a.callbackWebhookUrl(), "{" + String.join(",", a.scopes()) + "}",
                a.active(), a.disbursementEnabled(), a.primaryKeyRef(), a.secondaryKeyRef(), a.lastPingStatus(), a.lastPingAt() == null ? null : Timestamp.from(a.lastPingAt()), Timestamp.from(a.updatedAt()), a.version(), t, a.id(), before.version()) > 0;
    }

    @Override
    public GatewayPage list(String t, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from revenue_cycle.payment_gateway where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (cursor != null && !cursor.isBlank()) { sql.append(" and id > ?"); args.add(cursor); }
        sql.append(" order by id limit ?");
        args.add(limit + 1);
        List<Gateway> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcGatewayRepository::gateway, args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); next = rows.get(rows.size() - 1).id(); }
        return new GatewayPage(rows, next);
    }

    @Override
    public void insertLog(String t, Log l) {
        jdbc.update("insert into revenue_cycle.gateway_log (tenant_id, id, provider, scope, endpoint, http_status, phone_masked, amount_xaf, reference, transaction_status, response_snippet, recorded_by_actor, created_at) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, l.id(), l.provider(), l.scope(), l.endpoint(), l.httpStatus(), l.phoneMasked(), l.amountXaf(), l.reference(), l.transactionStatus(), l.responseSnippet(), l.recordedByActor(), Timestamp.from(l.createdAt()));
    }

    @Override
    public Optional<Log> findLog(String t, String id) {
        return jdbc.query("select " + LCOLS + " from revenue_cycle.gateway_log where tenant_id = ? and id = ?", JdbcGatewayRepository::log, t, id).stream().findFirst();
    }

    @Override
    public LogPage listLogs(String t, String provider, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + LCOLS + " from revenue_cycle.gateway_log where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (provider != null) { sql.append(" and provider = ?"); args.add(provider); }
        if (cursor != null && !cursor.isBlank()) {
            long c;
            try { c = Long.parseLong(cursor); } catch (NumberFormatException e) { throw new IllegalArgumentException("invalid cursor"); }
            sql.append(" and seq < ?"); args.add(c);
        }
        sql.append(" order by seq desc limit ?");
        args.add(limit + 1);
        List<Log> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcGatewayRepository::log, args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); next = String.valueOf(rows.get(rows.size() - 1).seq()); }
        return new LogPage(rows, next);
    }
}
