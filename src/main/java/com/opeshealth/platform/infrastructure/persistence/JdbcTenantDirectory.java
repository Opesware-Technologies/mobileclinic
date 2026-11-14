package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.TenantDirectory;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/** Lists tenant ids through the SECURITY DEFINER function platform.list_tenant_ids() (V1004); no RLS bypass for any business table. */
public class JdbcTenantDirectory implements TenantDirectory {
    private final JdbcTemplate jdbc;

    public JdbcTenantDirectory(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public List<String> tenantIds() {
        return jdbc.queryForList("select tenant_id from platform.list_tenant_ids() as tenant_id", String.class);
    }
}
