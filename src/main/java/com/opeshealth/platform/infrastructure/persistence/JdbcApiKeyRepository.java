package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.ApiKeyModels.*;
import com.opeshealth.platform.application.ApiKeyRepository;
import com.opeshealth.platform.domain.ApiProducts.Access;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** JdbcTemplate adapter. All tenant data is protected by RLS; the only cross-tenant read is the prefix lookup (see V1050). */
public class JdbcApiKeyRepository implements ApiKeyRepository {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate txt;

    public JdbcApiKeyRepository(JdbcTemplate jdbc, PlatformTransactionManager tm) {
        this.jdbc = jdbc;
        this.txt = new TransactionTemplate(tm);
    }

    private static Instant ts(ResultSet rs, String col) throws SQLException {
        Timestamp t = rs.getTimestamp(col);
        return t == null ? null : t.toInstant();
    }

    private static KeyRow key(ResultSet rs) throws SQLException {
        return new KeyRow(rs.getString("tenant_id"), rs.getString("key_id"), rs.getString("client_id"), rs.getString("prefix"), rs.getString("secret_hash"),
                rs.getString("created_by"), ts(rs, "created_at"), ts(rs, "expires_at"), ts(rs, "revoked_at"), rs.getString("rotated_to"));
    }

    private static Client client(ResultSet rs) throws SQLException {
        String[] f = (String[]) rs.getArray("facility_ids").getArray();
        int rl = rs.getInt("rate_limit_per_minute");
        Integer limit = rs.wasNull() ? null : rl;
        return new Client(rs.getString("tenant_id"), rs.getString("client_id"), rs.getString("name"), rs.getString("status"), new LinkedHashSet<>(List.of(f)),
                limit, rs.getString("created_by"), ts(rs, "created_at"), ts(rs, "revoked_at"));
    }

    @Override
    public Optional<KeyRow> findKeyByPrefix(String prefix) {
        return txt.execute(s -> {
            jdbc.queryForObject("select set_config('app.api_key_prefix', ?, true)", String.class, prefix);
            return jdbc.query("select * from platform.api_keys where prefix = ?", (rs, i) -> key(rs), prefix).stream().findFirst();
        });
    }

    @Override
    public Optional<Client> client(String tenantId, String clientId) {
        return jdbc.query("select * from platform.api_clients where tenant_id = ? and client_id = ?", (rs, i) -> client(rs), tenantId, clientId).stream().findFirst();
    }

    @Override
    public List<Client> clients(String tenantId, String afterId, int limit) {
        return jdbc.query("select * from platform.api_clients where tenant_id = ? and (?::text is null or client_id > ?) order by client_id limit ?",
                (rs, i) -> client(rs), tenantId, afterId, afterId, limit);
    }

    @Override
    public void insertClient(Client c) {
        jdbc.update("insert into platform.api_clients (tenant_id, client_id, name, status, facility_ids, rate_limit_per_minute, created_by, created_at) values (?,?,?,?,?::text[],?,?,?)",
                c.tenantId(), c.clientId(), c.name(), c.status(), "{" + String.join(",", c.facilityIds().stream().map(JdbcApiKeyRepository::quote).toList()) + "}",
                c.rateLimitPerMinute(), c.createdBy(), Timestamp.from(c.createdAt()));
    }

    private static String quote(String s) { return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""; }

    @Override
    public void revokeClient(String tenantId, String clientId, String actor, Instant now) {
        jdbc.update("update platform.api_clients set status = 'revoked', revoked_at = ?, revoked_by = ? where tenant_id = ? and client_id = ? and status = 'active'",
                Timestamp.from(now), actor, tenantId, clientId);
    }

    @Override
    public Optional<KeyRow> key(String tenantId, String keyId) {
        return jdbc.query("select * from platform.api_keys where tenant_id = ? and key_id = ?", (rs, i) -> key(rs), tenantId, keyId).stream().findFirst();
    }

    @Override
    public List<KeyRow> keys(String tenantId, String clientId, String afterId, int limit) {
        return jdbc.query("select * from platform.api_keys where tenant_id = ? and client_id = ? and (?::text is null or key_id > ?) order by key_id limit ?",
                (rs, i) -> key(rs), tenantId, clientId, afterId, afterId, limit);
    }

    @Override
    public Map<String, Access> scopes(String tenantId, String keyId) {
        Map<String, Access> out = new LinkedHashMap<>();
        jdbc.query("select product_id, access from platform.api_key_scopes where tenant_id = ? and key_id = ? order by product_id",
                rs -> { out.put(rs.getString(1), Access.fromDb(rs.getString(2))); }, tenantId, keyId);
        return out;
    }

    @Override
    public void insertKey(KeyRow k, Map<String, Access> scopes) {
        jdbc.update("insert into platform.api_keys (tenant_id, key_id, client_id, prefix, secret_hash, created_by, created_at, expires_at) values (?,?,?,?,?,?,?,?)",
                k.tenantId(), k.keyId(), k.clientId(), k.prefix(), k.secretHash(), k.createdBy(), Timestamp.from(k.createdAt()), Timestamp.from(k.expiresAt()));
        for (var e : scopes.entrySet()) {
            jdbc.update("insert into platform.api_key_scopes (tenant_id, key_id, product_id, access) values (?,?,?,?)", k.tenantId(), k.keyId(), e.getKey(), e.getValue().db());
        }
    }

    @Override
    public void revokeKey(String tenantId, String keyId, String actor, Instant now) {
        jdbc.update("update platform.api_keys set revoked_at = ?, revoked_by = ? where tenant_id = ? and key_id = ? and revoked_at is null", Timestamp.from(now), actor, tenantId, keyId);
    }

    @Override
    public void expireKeyAt(String tenantId, String keyId, Instant at, String rotatedTo) {
        jdbc.update("update platform.api_keys set expires_at = ?, rotated_to = ? where tenant_id = ? and key_id = ?", Timestamp.from(at), rotatedTo, tenantId, keyId);
    }

    @Override
    public void revokeKeysOfClient(String tenantId, String clientId, String actor, Instant now) {
        jdbc.update("update platform.api_keys set revoked_at = ?, revoked_by = ? where tenant_id = ? and client_id = ? and revoked_at is null", Timestamp.from(now), actor, tenantId, clientId);
    }

    @Override
    public void insertUsage(UsageEvent e) {
        jdbc.update("insert into platform.api_usage_events (event_id, tenant_id, key_id, client_id, product_id, http_method, status_code, outcome, occurred_at) values (?,?,?,?,?,?,?,?,?)",
                UUID.fromString(e.eventId()), e.tenantId(), e.keyId(), e.clientId(), e.productId(), e.method(), e.status(), e.outcome(), Timestamp.from(e.occurredAt()));
    }

    @Override
    public UsagePage usage(String tenantId, Instant from, Instant to, String productId, String keyId, String cursor, int limit) {
        String curDay = null, curKey = null, curProduct = null;
        if (cursor != null) {
            String[] p = cursor.split("\\|", -1);
            if (p.length != 3) throw new IllegalArgumentException("invalid cursor");
            curDay = p[0];
            curKey = p[1];
            curProduct = p[2];
            java.time.LocalDate.parse(curDay);
        }
        String sql = "select day, key_id, product, calls, errors, rate_limited from ("
                + " select (occurred_at at time zone 'UTC')::date as day, key_id, coalesce(product_id, '-') as product, count(*) as calls,"
                + " count(*) filter (where status_code >= 400 and outcome <> 'rate_limited') as errors, count(*) filter (where outcome = 'rate_limited') as rate_limited"
                + " from platform.api_usage_events where tenant_id = ? and occurred_at >= ? and occurred_at < ?"
                + " and (?::text is null or product_id = ?) and (?::text is null or key_id = ?) group by 1, 2, 3) u"
                + " where (?::text is null or day < ?::date or (day = ?::date and (key_id, product) > (?, ?)))"
                + " order by day desc, key_id, product limit ?";
        List<UsageRow> rows = new ArrayList<>(jdbc.query(sql, (rs, i) -> new UsageRow(rs.getString("day"), rs.getString("key_id"), rs.getString("product"),
                        rs.getLong("calls"), rs.getLong("errors"), rs.getLong("rate_limited")),
                tenantId, Timestamp.from(from), Timestamp.from(to), productId, productId, keyId, keyId, curDay, curDay, curDay, curKey, curProduct, limit + 1));
        String next = null;
        if (rows.size() > limit) {
            rows.remove(rows.size() - 1);
            UsageRow last = rows.get(rows.size() - 1);
            next = last.day() + "|" + last.keyId() + "|" + last.productId();
        }
        return new UsagePage(rows, next);
    }

    @Override
    public void audit(String tenantId, String actor, String action, String entityType, String entityId, Instant at) {
        jdbc.update("insert into platform.audit_log_entries (entry_id, tenant_id, actor_id, action, entity_type, entity_id, occurred_at) values (?,?,?,?,?,?,?)",
                UUID.randomUUID(), tenantId, actor, action, entityType, entityId, Timestamp.from(at));
    }
}
