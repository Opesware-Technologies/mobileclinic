package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcTenantFeatureFlags implements TenantFeatureFlags {
    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;

    public JdbcTenantFeatureFlags(TenantScopedTransactions tx, JdbcTemplate jdbc) {
        this.tx = tx;
        this.jdbc = jdbc;
    }

    @Override
    public boolean aiEnabled(TenantContext ctx) {
        Boolean v = tx.execute(ctx, () -> jdbc.query(
                "select ai_enabled from platform.tenants where tenant_id = ?",
                rs -> rs.next() ? rs.getBoolean(1) : Boolean.FALSE, ctx.tenantId()));
        return Boolean.TRUE.equals(v);
    }

    @Override
    public boolean isEnabled(TenantContext ctx, String flag) {
        Boolean v = tx.execute(ctx, () -> jdbc.query(
                "select enabled from platform.tenant_feature_flags where tenant_id = ? and flag = ?",
                rs -> rs.next() ? rs.getBoolean(1) : Boolean.FALSE, ctx.tenantId(), flag));
        return Boolean.TRUE.equals(v);
    }
}
