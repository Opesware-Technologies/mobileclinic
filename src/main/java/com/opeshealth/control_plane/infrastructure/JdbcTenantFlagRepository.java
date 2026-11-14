package com.opeshealth.control_plane.infrastructure;

import com.opeshealth.control_plane.application.TenantFlagRepository;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/** Calls platform.cp_get_tenant_flags / cp_set_tenant_flag (V1072). The app role has no write grant on the flags table. */
public class JdbcTenantFlagRepository implements TenantFlagRepository {
    private final JdbcTemplate jdbc;

    public JdbcTenantFlagRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public List<Flag> flags(String tenantId) {
        return jdbc.query("select module, enabled, explicit from platform.cp_get_tenant_flags(?)", (rs, i) -> new Flag(rs.getString(1), rs.getBoolean(2), rs.getBoolean(3)), tenantId);
    }

    @Override
    public Change set(String tenantId, String module, Boolean enabled) {
        return jdbc.queryForObject("select found, old_explicit, old_enabled, new_explicit, new_enabled from platform.cp_set_tenant_flag(?, ?, ?)",
                (rs, i) -> new Change(rs.getBoolean(1), new Flag(module, rs.getBoolean(3), rs.getBoolean(2)), new Flag(module, rs.getBoolean(5), rs.getBoolean(4))), tenantId, module, enabled);
    }
}
