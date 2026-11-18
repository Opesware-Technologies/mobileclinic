package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.BillingStanding;
import com.opeshealth.platform.domain.BillingStanding.Standing;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/** The caller's OWN tenant's platform billing standing (V36830 billing_standing()). Any failure to read it is UNCONFIGURED: a billing problem must never block care. */
public class BillingStandingService {
    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public BillingStandingService(TenantScopedTransactions tx, JdbcTemplate jdbc, Clock clock) { this.tx = tx; this.jdbc = jdbc; this.clock = clock; }

    public Standing current(TenantContext ctx) {
        try {
            return tx.execute(ctx, () -> {
                List<Standing> rows = jdbc.query("select grace_days, after_grace_action, overdue_since from platform.billing_standing()", (rs, i) -> {
                    int g = rs.getInt(1);
                    Integer grace = rs.wasNull() ? null : g;
                    Timestamp o = rs.getTimestamp(3);
                    return BillingStanding.evaluate(grace, rs.getString(2), o == null ? null : o.toInstant(), Instant.now(clock));
                });
                return rows.isEmpty() ? Standing.UNCONFIGURED : rows.get(0);
            });
        } catch (RuntimeException e) {
            return Standing.UNCONFIGURED;
        }
    }
}
