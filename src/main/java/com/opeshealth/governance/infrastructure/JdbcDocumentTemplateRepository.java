package com.opeshealth.governance.infrastructure;

import com.opeshealth.governance.application.DocumentTemplateService.Page;
import com.opeshealth.governance.application.DocumentTemplateService.Repo;
import com.opeshealth.governance.application.DocumentTemplateService.Template;
import com.opeshealth.governance.application.DocumentTemplateService.Version;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcDocumentTemplateRepository implements Repo {
    private static final String COLS = "id, facility_id, name, template_type, content, status, version, created_at, created_by, updated_at, updated_by";
    private final JdbcTemplate jdbc;

    public JdbcDocumentTemplateRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void insert(String tenantId, Template t) {
        jdbc.update("insert into governance.document_template (tenant_id, id, facility_id, name, template_type, content, status, version, created_at, created_by, updated_at, updated_by) values (?,?,?,?,?,?,?,?,?,?,?,?)",
                tenantId, t.id(), t.facilityId(), t.name(), t.templateType(), t.content(), t.status(), t.version(), Timestamp.from(t.createdAt()), t.createdBy(), Timestamp.from(t.updatedAt()), t.updatedBy());
    }

    @Override
    public Optional<Template> find(String tenantId, String id) {
        return jdbc.query("select " + COLS + " from governance.document_template where tenant_id = ? and id = ?", (rs, i) -> map(rs), tenantId, id).stream().findFirst();
    }

    @Override
    public boolean update(String tenantId, Template t, long expectedVersion) {
        return jdbc.update("update governance.document_template set name = ?, content = ?, status = ?, version = ?, updated_at = ?, updated_by = ? where tenant_id = ? and id = ? and version = ?",
                t.name(), t.content(), t.status(), t.version(), Timestamp.from(t.updatedAt()), t.updatedBy(), tenantId, t.id(), expectedVersion) == 1;
    }

    @Override
    public void appendVersion(String tenantId, Version v) {
        jdbc.update("insert into governance.document_template_version (tenant_id, template_id, version, name, content, status, created_at, created_by) values (?,?,?,?,?,?,?,?)",
                tenantId, v.templateId(), v.version(), v.name(), v.content(), v.status(), Timestamp.from(v.createdAt()), v.createdBy());
    }

    @Override
    public Page<Template> list(String tenantId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from governance.document_template where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(tenantId));
        if (cursor != null && !cursor.isBlank()) {
            String[] c = decode(cursor);
            sql.append(" and (created_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0]))); args.add(c[1]);
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Template> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> map(rs), args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); var l = rows.get(limit - 1); next = encode(l.createdAt() + "|" + l.id()); }
        return new Page<>(rows, next);
    }

    @Override
    public Page<Version> versions(String tenantId, String id, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select template_id, version, name, content, status, created_at, created_by from governance.document_template_version where tenant_id = ? and template_id = ?");
        List<Object> args = new ArrayList<>(List.of(tenantId, id));
        if (cursor != null && !cursor.isBlank()) {
            try { sql.append(" and version < ?"); args.add(Long.parseLong(decode(cursor)[0])); }
            catch (RuntimeException e) { throw new com.opeshealth.governance.application.GovernanceException(com.opeshealth.governance.application.GovernanceException.Kind.INVALID, "invalid cursor"); }
        }
        sql.append(" order by version desc limit ?");
        args.add(limit + 1);
        List<Version> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> new Version(rs.getString(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant(), rs.getString(7)), args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); next = encode(String.valueOf(rows.get(limit - 1).version())); }
        return new Page<>(rows, next);
    }

    private static String[] decode(String cursor) {
        try { return new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2); }
        catch (RuntimeException e) { throw new com.opeshealth.governance.application.GovernanceException(com.opeshealth.governance.application.GovernanceException.Kind.INVALID, "invalid cursor"); }
    }

    private static String encode(String s) { return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes()); }

    private static Template map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Template(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getLong(7),
                rs.getTimestamp(8).toInstant(), rs.getString(9), rs.getTimestamp(10).toInstant(), rs.getString(11));
    }
}
