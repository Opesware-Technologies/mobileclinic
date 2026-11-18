package com.opeshealth.research_ctms.infrastructure;

import com.opeshealth.research_ctms.application.InteropPartnerRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

public class JdbcInteropPartnerRepository implements InteropPartnerRepository {
    private static final String COLS = "id, name, protocol, base_url, active, version, created_by, created_at, updated_at";
    private static final RowMapper<Partner> MAP = (rs, i) -> new Partner(rs.getLong("id"), rs.getString("name"), rs.getString("protocol"), rs.getString("base_url"), rs.getBoolean("active"),
            rs.getInt("version"), rs.getString("created_by"), rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant());
    private final JdbcTemplate jdbc;

    public JdbcInteropPartnerRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override public Partner insert(String tenantId, String name, String protocol, String baseUrl, boolean active, String actor) {
        return jdbc.queryForObject("INSERT INTO research_ctms.interop_partner_endpoint (tenant_id, name, protocol, base_url, active, created_by) VALUES (?,?,?,?,?,?) RETURNING " + COLS, MAP, tenantId, name, protocol, baseUrl, active, actor);
    }

    @Override public List<Partner> list(String tenantId, long afterId, int limit) {
        return jdbc.query("SELECT " + COLS + " FROM research_ctms.interop_partner_endpoint WHERE tenant_id = ? AND id > ? ORDER BY id LIMIT ?", MAP, tenantId, afterId, limit);
    }

    @Override public Optional<Partner> find(String tenantId, long id) {
        return jdbc.query("SELECT " + COLS + " FROM research_ctms.interop_partner_endpoint WHERE tenant_id = ? AND id = ?", MAP, tenantId, id).stream().findFirst();
    }

    @Override public Optional<Partner> update(String tenantId, long id, int expectedVersion, String name, String protocol, String baseUrl, boolean active) {
        return jdbc.query("UPDATE research_ctms.interop_partner_endpoint SET name = ?, protocol = COALESCE(?, protocol), base_url = ?, active = ?, version = version + 1, updated_at = now() WHERE tenant_id = ? AND id = ? AND version = ? RETURNING " + COLS,
                MAP, name, protocol, baseUrl, active, tenantId, id, expectedVersion).stream().findFirst();
    }
}
