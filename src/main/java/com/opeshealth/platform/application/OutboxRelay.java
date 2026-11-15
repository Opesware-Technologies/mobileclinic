package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

/** Transactional-outbox relay for ONE tenant (RLS applies). At-least-once; consumers dedupe on event_id. */
public class OutboxRelay {
    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;
    private final MessagePublisherPort publisher;
    private final int batchSize;
    private final OpesMetrics metrics;

    public OutboxRelay(TenantScopedTransactions tx, JdbcTemplate jdbc, MessagePublisherPort publisher, int batchSize) {
        this(tx, jdbc, publisher, batchSize, OpesMetrics.NOOP);
    }

    /** With metrics (D270): after each pass the tenant's remaining backlog (count, oldest age) feeds the untagged outbox gauges. */
    public OutboxRelay(TenantScopedTransactions tx, JdbcTemplate jdbc, MessagePublisherPort publisher, int batchSize, OpesMetrics metrics) {
        this.metrics = metrics == null ? OpesMetrics.NOOP : metrics;
        this.tx = tx;
        this.jdbc = jdbc;
        this.publisher = publisher;
        this.batchSize = batchSize;
    }

    /** @return number of events published. */
    public int relay(TenantContext ctx) {
        return tx.execute(ctx, () -> {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "select event_id::text as event_id, event_type, payload::text as payload, aggregate_type, aggregate_id "
                            + "from platform.outbox_events where published_at is null "
                            + "order by occurred_at limit ? for update skip locked", batchSize);
            int ok = 0;
            for (Map<String, Object> r : rows) {
                String id = (String) r.get("event_id");
                try {
                    publisher.publish(id, ctx.tenantId(), (String) r.get("event_type"), (String) r.get("payload"),
                            Map.of("aggregateType", String.valueOf(r.get("aggregate_type")),
                                    "aggregateId", String.valueOf(r.get("aggregate_id"))));
                    jdbc.update("update platform.outbox_events set published_at = now(), attempts = attempts + 1 where event_id = ?::uuid", id);
                    ok++;
                } catch (RuntimeException e) {
                    jdbc.update("update platform.outbox_events set attempts = attempts + 1 where event_id = ?::uuid", id);
                }
            }
            if (metrics != OpesMetrics.NOOP) {
                Map<String, Object> b = jdbc.queryForMap("select count(*) as n, coalesce(extract(epoch from (now() - min(occurred_at))), 0) as age "
                        + "from platform.outbox_events where published_at is null");
                metrics.outboxBacklog(ctx.tenantId(), ((Number) b.get("n")).longValue(), ((Number) b.get("age")).longValue());
            }
            return ok;
        });
    }
}
