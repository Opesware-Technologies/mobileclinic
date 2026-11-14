package com.opeshealth.platform.infrastructure.observability;

import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.boot.health.contributor.AbstractHealthIndicator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Readiness member "migrations" (D272): DOWN when the Flyway schema history records a failed migration, when an in-process Flyway (if one is
 * configured) reports pending migrations, or, when {@code opes.health.migrations.required=true}, when no readable schema history exists.
 * With {@code required=false} (the default, because production migrates out of band with the owner role and the app role may not be granted
 * SELECT on the history table) a missing/unreadable history reports UP with {@code state=unmanaged}. A DB error never throws out of the
 * indicator: the health framework turns it into DOWN, so readiness fails while the process (liveness) stays up. Details are fixed strings and
 * counts only.
 */
public class MigrationsHealthIndicator extends AbstractHealthIndicator {
    private final JdbcTemplate jdbc;
    private final Flyway flyway;
    private final boolean required;

    public MigrationsHealthIndicator(DataSource dataSource, Flyway flyway, boolean required) {
        super("migrations health check failed");
        this.jdbc = new JdbcTemplate(dataSource);
        this.jdbc.setQueryTimeout(5);
        this.flyway = flyway;
        this.required = required;
    }

    @Override
    protected void doHealthCheck(Health.Builder b) {
        if (flyway != null) {
            int pending = flyway.info().pending().length;
            if (pending > 0) {
                b.down().withDetail("state", "pending").withDetail("pending", pending);
                return;
            }
        }
        Map<String, Object> row;
        try {
            row = jdbc.queryForMap("select count(*) as applied, sum(case when success then 0 else 1 end) as failed from flyway_schema_history");
        } catch (org.springframework.jdbc.CannotGetJdbcConnectionException e) {
            throw e; // DB unreachable: DOWN
        } catch (org.springframework.dao.DataAccessException e) {
            if (required) b.down().withDetail("state", "missing");
            else b.up().withDetail("state", "unmanaged");
            return;
        }
        long applied = ((Number) row.get("applied")).longValue();
        Number failedN = (Number) row.get("failed");
        long failed = failedN == null ? 0 : failedN.longValue();
        if (failed > 0) b.down().withDetail("state", "failed").withDetail("failed", failed);
        else if (applied == 0 && required) b.down().withDetail("state", "empty");
        else b.up().withDetail("state", "validated").withDetail("applied", applied);
    }
}
