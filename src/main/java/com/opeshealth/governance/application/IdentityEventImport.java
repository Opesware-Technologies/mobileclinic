package com.opeshealth.governance.application;

import com.opeshealth.governance.domain.AuditEntries.Extra;
import com.opeshealth.governance.domain.AuditEntries.Status;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantJob;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Imports identity-provider sign-in events into the tenant audit chain (tenant job; property opes.audit.keycloak-import.enabled, default OFF):
 * <ul>
 *   <li>LOGIN_ERROR, error user_temporarily_disabled (brute-force lockout) or user_disabled -> ACCOUNT_LOCKED</li>
 *   <li>LOGIN_ERROR, any other error with a known user -> LOGIN_FAILED</li>
 *   <li>REFRESH_TOKEN_ERROR whose reason mentions token reuse -> TOKEN_REUSE_DETECTED</li>
 *   <li>admin event UPDATE on a USER whose representation has "enabled":false -> ACCOUNT_LOCKED</li>
 * </ul>
 * Events are attributed to the subject (the user whose sign-in failed) and kept only when that subject is a member of the tenant; events without a user
 * (unknown username) cannot be attributed and are skipped. The Keycloak error codes are "verification required" against the deployed Keycloak version.
 */
public class IdentityEventImport implements TenantJob {
    public static final String NAME = "governance.identity_event_import";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record Mapped(String action, String subject, String eventKey, Instant time, Map<String, Object> after) {}

    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final IdentityEventSource source;
    private final Clock clock;
    private final Duration firstLookback;
    private final int batch;

    public IdentityEventImport(TenantScopedTransactions tx, JdbcTemplate jdbc, AuditService audit, IdentityEventSource source, Clock clock, Duration firstLookback, int batch) {
        this.tx = tx; this.jdbc = jdbc; this.audit = audit; this.source = source; this.clock = clock; this.firstLookback = firstLookback; this.batch = Math.max(1, Math.min(batch, 1000));
    }

    @Override public String name() { return NAME; }

    // ---- mapping (pure) ------------------------------------------------------------------------------------------------------
    public static Optional<Mapped> map(IdentityEventSource.LoginEvent e) {
        if (e == null || e.userId() == null || e.userId().isBlank() || e.time() == null || e.type() == null) return Optional.empty();
        String err = e.error() == null ? "" : e.error();
        String action = null;
        if ("LOGIN_ERROR".equals(e.type())) action = ("user_temporarily_disabled".equals(err) || "user_disabled".equals(err)) ? "ACCOUNT_LOCKED" : "LOGIN_FAILED";
        else if ("REFRESH_TOKEN_ERROR".equals(e.type())) {
            String reason = e.details() == null ? "" : String.valueOf(e.details().getOrDefault("reason", "")).toLowerCase(java.util.Locale.ROOT);
            if (reason.contains("reuse") || err.contains("reuse")) action = "TOKEN_REUSE_DETECTED";
        }
        if (action == null) return Optional.empty();
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("source", "keycloak");
        after.put("eventType", e.type());
        after.put("error", token(err));
        after.put("clientId", token(e.clientId()));
        return Optional.of(new Mapped(action, e.userId(), key("l", e.id(), e.time() + "|" + e.type() + "|" + e.userId() + "|" + e.sessionId() + "|" + err), e.time(), after));
    }

    public static Optional<Mapped> map(IdentityEventSource.AdminEvent e) {
        if (e == null || e.time() == null || !"USER".equals(e.resourceType()) || !"UPDATE".equals(e.operationType()) || e.resourcePath() == null) return Optional.empty();
        String[] parts = e.resourcePath().split("/");
        if (parts.length != 2 || !"users".equals(parts[0]) || !parts[1].matches("[A-Za-z0-9-]{1,64}")) return Optional.empty();
        if (e.representation() == null) return Optional.empty();
        try {
            var n = JSON.readTree(e.representation());
            if (n == null || !n.has("enabled") || n.get("enabled").asBoolean(true)) return Optional.empty();
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("source", "keycloak_admin");
        after.put("operation", "UPDATE");
        after.put("enabled", false);
        return Optional.of(new Mapped("ACCOUNT_LOCKED", parts[1], key("a", e.id(), e.time() + "|" + e.resourcePath()), e.time(), after));
    }

    private static String key(String prefix, String id, String fallback) {
        if (id != null && id.matches("[A-Za-z0-9-]{1,64}")) return prefix + ":" + id;
        return prefix + ":" + IdempotencyKeys.sha256(fallback).substring(0, 64);
    }

    /** Keeps only a short code (error codes and client ids are tokens); anything else becomes null. */
    static String token(String s) { return s != null && s.matches("[A-Za-z0-9_.:-]{1,80}") ? s : null; }

    // ---- job ---------------------------------------------------------------------------------------------------------------
    @Override
    public int run(TenantContext ctx) {
        int n = 0;
        n += stream(ctx, "login", from -> source.loginEvents(from, batch).stream().map(e -> new Object[] {e.time(), map(e).orElse(null)}).toList());
        n += stream(ctx, "admin", from -> source.adminEvents(from, batch).stream().map(e -> new Object[] {e.time(), map(e).orElse(null)}).toList());
        return n;
    }

    private int stream(TenantContext ctx, String stream, java.util.function.Function<Instant, List<Object[]>> fetch) {
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        Instant from = tx.execute(ctx, () -> jdbc.query("select last_time from governance.idp_event_import_cursor where tenant_id = ? and stream = ?",
                (rs, i) -> rs.getTimestamp(1).toInstant(), ctx.tenantId(), stream).stream().findFirst().orElse(now.minus(firstLookback)));
        List<Object[]> events = fetch.apply(from);
        int n = 0;
        Instant last = from;
        for (Object[] row : events) {
            Instant t = (Instant) row[0];
            if (t != null && t.isAfter(last)) last = t;
            Mapped m = (Mapped) row[1];
            if (m == null) continue;
            if (importOne(ctx, m)) n++;
        }
        final Instant cursor = last;
        tx.execute(ctx, () -> jdbc.update("insert into governance.idp_event_import_cursor (tenant_id, stream, last_time, updated_at) values (?,?,?,?) on conflict (tenant_id, stream) do update set "
                + "last_time = excluded.last_time, updated_at = excluded.updated_at", ctx.tenantId(), stream, Timestamp.from(cursor), Timestamp.from(now)));
        return n;
    }

    private boolean importOne(TenantContext ctx, Mapped m) {
        return tx.execute(ctx, () -> {
            Integer member = jdbc.queryForObject("select count(*) from platform.user_memberships where tenant_id = ? and subject_id = ?", Integer.class, ctx.tenantId(), m.subject());
            if (member == null || member == 0) return false;
            int fresh = jdbc.update("insert into governance.idp_event_import (tenant_id, event_key, event_time, action, imported_at) values (?,?,?,?,?) on conflict do nothing",
                    ctx.tenantId(), m.eventKey(), Timestamp.from(m.time()), m.action(), Timestamp.from(Instant.now(clock)));
            if (fresh == 0) return false;
            TenantContext subject = new TenantContext(ctx.tenantId(), Set.of(TenantContext.ALL_FACILITIES), m.subject(), Set.of(), false);
            audit.record(subject, null, m.action(), m.subject(), "Identity provider event (" + m.after().get("eventType") + ") imported", Status.FAILURE,
                    new Extra(null, JSON.writeValueAsString(m.after()), null, null, null, m.time()));
            return true;
        });
    }
}
