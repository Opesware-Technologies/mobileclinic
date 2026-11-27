package com.opeshealth.platform.infrastructure.workspace;

import com.opeshealth.platform.application.workspace.WorkspaceRepository;
import com.opeshealth.platform.domain.Workspaces;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** JdbcTemplate adapter; runs inside the caller's tenant-bound transaction (forced RLS on facilities and overrides; the catalogue is read-only reference data). */
public class JdbcWorkspaceRepository implements WorkspaceRepository {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final JdbcTemplate jdbc;

    public JdbcWorkspaceRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    static List<String> list(ResultSet rs, String col) throws SQLException {
        Array a = rs.getArray(col);
        return a == null ? null : List.of((String[]) a.getArray());
    }

    static Map<String, String> strings(String json) {
        Map<String, String> m = new LinkedHashMap<>();
        if (json == null) return m;
        for (var e : JSON.readTree(json).properties()) if (e.getValue().isString()) m.put(e.getKey(), e.getValue().asString());
        return m;
    }

    static Map<String, List<String>> lists(String json) {
        Map<String, List<String>> m = new LinkedHashMap<>();
        if (json == null) return m;
        for (var e : JSON.readTree(json).properties()) {
            List<String> l = new ArrayList<>();
            if (e.getValue().isArray()) for (JsonNode n : e.getValue()) if (n.isString()) l.add(n.asString());
            m.put(e.getKey(), List.copyOf(l));
        }
        return m;
    }

    @Override
    public Workspaces.Catalogue catalogue() {
        Integer v = jdbc.queryForObject("select catalogue_version from platform.workspace_meta", Integer.class);
        var services = jdbc.query("select service_key, is_common, sort_order, label_en, label_fr, modules, web_screens from platform.workspace_service order by sort_order, service_key",
                (rs, i) -> new Workspaces.Service(rs.getString(1), rs.getBoolean(2), rs.getInt(3), rs.getString(4), rs.getString(5), list(rs, "modules"), list(rs, "web_screens")));
        var items = jdbc.query("select kind, item_key, services, roles, route, sort_order from platform.workspace_item order by kind, sort_order, item_key",
                (rs, i) -> new Workspaces.Item(rs.getString(1), rs.getString(2), list(rs, "services"), list(rs, "roles"), rs.getString(5), rs.getInt(6)));
        Map<String, Workspaces.Profile> profiles = new LinkedHashMap<>();
        jdbc.query("select facility_type, label_en, label_fr, default_services, extra_web_screens, landing::text, home_order::text from platform.workspace_profile order by facility_type",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> { profiles.put(rs.getString(1), new Workspaces.Profile(rs.getString(1), rs.getString(2), rs.getString(3), list(rs, "default_services"),
                        list(rs, "extra_web_screens"), strings(rs.getString(6)), lists(rs.getString(7)))); });
        return new Workspaces.Catalogue(v == null ? 1 : v, services, items, profiles);
    }

    @Override
    public Optional<Facility> facility(String facilityId) {
        return jdbc.query("select facility_id, display_name, facility_type, services, version from platform.facilities where tenant_id = platform.current_tenant_id() and facility_id = ?",
                (rs, i) -> new Facility(rs.getString(1), rs.getString(2), rs.getString(3), list(rs, "services"), rs.getLong(5)), facilityId).stream().findFirst();
    }

    @Override
    public Workspaces.Override override(String facilityType) {
        return jdbc.query("select hidden_items, landing::text, home_order::text from platform.workspace_override where tenant_id = platform.current_tenant_id() and facility_type = ?",
                (rs, i) -> new Workspaces.Override(Set.copyOf(list(rs, "hidden_items")), strings(rs.getString(2)), lists(rs.getString(3))), facilityType)
                .stream().findFirst().orElse(Workspaces.Override.NONE);
    }

    @Override
    public boolean updateServices(String facilityId, String facilityType, List<String> services, long expectedVersion, Instant now, String by) {
        return jdbc.update("update platform.facilities set facility_type = ?, services = ?::text[], version = version + 1, services_updated_at = ?, services_updated_by = ? "
                        + "where tenant_id = platform.current_tenant_id() and facility_id = ? and version = ?",
                facilityType, "{" + String.join(",", services) + "}", Timestamp.from(now), by, facilityId, expectedVersion) == 1;
    }
}
