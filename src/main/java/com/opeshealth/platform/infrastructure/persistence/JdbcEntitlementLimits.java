package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.EntitlementLimits;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/** Reads platform.tenant_entitlements() (V1791): a SECURITY DEFINER function that returns only the bound tenant's own plan limits. */
public class JdbcEntitlementLimits implements EntitlementLimits {
    private final JdbcTemplate jdbc;

    public JdbcEntitlementLimits(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Limits current() {
        List<Limits> r = jdbc.query("select max_beds, max_active_staff_users, max_facilities from platform.tenant_entitlements()",
                (rs, i) -> new Limits(rs.getObject(1) == null ? null : rs.getLong(1), rs.getObject(2) == null ? null : rs.getLong(2), rs.getObject(3) == null ? null : rs.getLong(3)));
        return r.isEmpty() ? Limits.UNLIMITED : r.get(0);
    }
}
