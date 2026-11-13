package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.OutboxReader;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcOutboxReader implements OutboxReader {
    private final JdbcTemplate jdbc;
    private final TenantScopedTransactions tx;

    public JdbcOutboxReader(TenantScopedTransactions tx, JdbcTemplate jdbc) { this.tx = tx; this.jdbc = jdbc; }

    @Override
    public List<Event> after(TenantContext ctx, String eventType, Instant afterAt, String afterEventId, int limit) {
        return tx.execute(ctx, () -> {
            String base = "select event_id::text, facility_id, aggregate_type, aggregate_id, event_type, payload::text, occurred_at from platform.outbox_events where tenant_id = ? and event_type = ?";
            if (afterAt == null) {
                return jdbc.query(base + " order by occurred_at, event_id limit ?", (rs, i) -> map(rs), ctx.tenantId(), eventType, limit);
            }
            return jdbc.query(base + " and (occurred_at, event_id::text) > (?, ?) order by occurred_at, event_id limit ?", (rs, i) -> map(rs),
                    ctx.tenantId(), eventType, Timestamp.from(afterAt), afterEventId, limit);
        });
    }

    private static Event map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Event(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toInstant());
    }
}
