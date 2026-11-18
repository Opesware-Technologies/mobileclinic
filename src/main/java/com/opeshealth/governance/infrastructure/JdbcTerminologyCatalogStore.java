package com.opeshealth.governance.infrastructure;

import com.opeshealth.governance.application.TerminologyCatalogService.*;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC adapter of the terminology catalogue; runs inside the tenant-scoped transaction (forced RLS). Every query leads with tenant_id. */
public class JdbcTerminologyCatalogStore implements Store {
    private final JdbcTemplate jdbc;

    public JdbcTerminologyCatalogStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant ts(java.sql.ResultSet rs, String c) throws java.sql.SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }

    private static final String SYS = "select id, name, uri, version, status, created_at, created_by, row_version from governance.code_system where tenant_id = ?";
    private static final org.springframework.jdbc.core.RowMapper<CodeSystem> SYS_MAP = (rs, n) -> new CodeSystem(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), ts(rs, "created_at"), rs.getString(7), rs.getLong(8));
    private static final String ELE = "select id, concept_map_id, source_code, target_code, status, maker, made_at, checker, decided_at, decision_note from governance.concept_map_element where tenant_id = ?";
    private static final org.springframework.jdbc.core.RowMapper<Element> ELE_MAP = (rs, n) -> new Element(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), ts(rs, "made_at"), rs.getString(8), ts(rs, "decided_at"), rs.getString(10));

    @Override public void insertSystem(String t, CodeSystem s) {
        jdbc.update("insert into governance.code_system (tenant_id, id, name, uri, version, status, created_at, created_by, row_version) values (?,?,?,?,?,?,?,?,?)", t, s.id(), s.name(), s.uri(), s.version(), s.status(), Timestamp.from(s.createdAt()), s.createdBy(), s.rowVersion());
    }
    @Override public Optional<CodeSystem> findSystem(String t, String id) { return jdbc.query(SYS + " and id = ?", SYS_MAP, t, id).stream().findFirst(); }
    @Override public List<CodeSystem> listSystems(String t, int limit) { return jdbc.query(SYS + " order by created_at desc, id desc limit ?", SYS_MAP, t, limit); }
    @Override public boolean setStatus(String t, String id, String status, long v) { return jdbc.update("update governance.code_system set status = ?, row_version = row_version + 1 where tenant_id = ? and id = ? and row_version = ?", status, t, id, v) == 1; }

    @Override public boolean insertConcept(String t, Concept c, Instant at, String by) {
        return jdbc.update("insert into governance.code_concept (tenant_id, code_system_id, code, display, code_lc, display_lc, created_at, created_by) values (?,?,?,?,?,?,?,?) on conflict do nothing",
                t, c.codeSystemId(), c.code(), c.display(), c.code().toLowerCase(Locale.ROOT), c.display().toLowerCase(Locale.ROOT), Timestamp.from(at), by) == 1;
    }
    @Override public List<Concept> search(String t, String systemId, String p, int limit) {
        String like = p.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        String sql = "select code_system_id, code, display from governance.code_concept where tenant_id = ? and (display_lc like ? or code_lc like ?)" + (systemId == null || systemId.isBlank() ? "" : " and code_system_id = ?")
                + " order by display_lc, code limit ?";
        return systemId == null || systemId.isBlank() ? jdbc.query(sql, (rs, n) -> new Concept(rs.getString(1), rs.getString(2), rs.getString(3)), t, like, like, limit)
                : jdbc.query(sql, (rs, n) -> new Concept(rs.getString(1), rs.getString(2), rs.getString(3)), t, like, like, systemId, limit);
    }
    @Override public boolean conceptExists(String t, String s, String code) { return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from governance.code_concept where tenant_id = ? and code_system_id = ? and code = ?)", Boolean.class, t, s, code)); }

    @Override public void insertMap(String t, ConceptMap m) {
        jdbc.update("insert into governance.concept_map (tenant_id, id, name, map_version, source_system_id, target_system_id, created_at, created_by) values (?,?,?,?,?,?,?,?)", t, m.id(), m.name(), m.mapVersion(), m.sourceSystemId(), m.targetSystemId(), Timestamp.from(m.createdAt()), m.createdBy());
    }
    private static final org.springframework.jdbc.core.RowMapper<ConceptMap> MAP_MAP = (rs, n) -> new ConceptMap(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getString(4), rs.getString(5), ts(rs, "created_at"), rs.getString(7));
    private static final String MAPQ = "select id, name, map_version, source_system_id, target_system_id, created_at, created_by from governance.concept_map where tenant_id = ?";
    @Override public Optional<ConceptMap> findMap(String t, String id) { return jdbc.query(MAPQ + " and id = ?", MAP_MAP, t, id).stream().findFirst(); }
    @Override public List<ConceptMap> listMaps(String t, int limit) { return jdbc.query(MAPQ + " order by created_at desc, id desc limit ?", MAP_MAP, t, limit); }
    @Override public int nextMapVersion(String t, String name) { return jdbc.queryForObject("select coalesce(max(map_version), 0) + 1 from governance.concept_map where tenant_id = ? and name = ?", Integer.class, t, name); }

    @Override public void insertElement(String t, Element e) {
        jdbc.update("insert into governance.concept_map_element (tenant_id, id, concept_map_id, source_code, target_code, status, maker, made_at) values (?,?,?,?,?,'draft',?,?)", t, e.id(), e.conceptMapId(), e.sourceCode(), e.targetCode(), e.maker(), Timestamp.from(e.madeAt()));
    }
    @Override public Optional<Element> findElement(String t, String id) { return jdbc.query(ELE + " and id = ?", ELE_MAP, t, id).stream().findFirst(); }
    @Override public List<Element> listElements(String t, String mapId, int limit) { return jdbc.query(ELE + " and concept_map_id = ? order by made_at desc, id desc limit ?", ELE_MAP, t, mapId, limit); }
    @Override public void decide(String t, String id, String status, String checker, Instant at, String note) {
        jdbc.update("update governance.concept_map_element set status = ?, checker = ?, decided_at = ?, decision_note = ? where tenant_id = ? and id = ?", status, checker, Timestamp.from(at), note, t, id);
    }
}
