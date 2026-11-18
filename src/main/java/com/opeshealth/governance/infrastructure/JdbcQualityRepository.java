package com.opeshealth.governance.infrastructure;

import com.opeshealth.governance.application.quality.QualityRepository;
import com.opeshealth.governance.domain.quality.Quality.*;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC adapter of the quality tables. RLS comes from the surrounding tenant transaction; the tenant is also in every predicate. */
public class JdbcQualityRepository implements QualityRepository {
    private static final String INC = "id, facility_id, incident_type, anonymous, reported_by, patient_id, occurred_at, location, description, status, severity_code, severity_version, triaged_by, triaged_at, "
            + "closed_by, closed_at, closure_summary, lessons, lessons_shared_by, lessons_shared_at, created_at, updated_at, version";
    private static final String CAPA = "id, incident_id, kind, description, owner_id, due_date, status, completion_note, completed_at, created_by, created_at, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcQualityRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant ts(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static SeverityLevel level(ResultSet rs, int n) throws SQLException {
        return new SeverityLevel(rs.getString("code"), rs.getString("label_en"), rs.getString("label_fr"), rs.getInt("rank"), rs.getBoolean("requires_rca"), rs.getBoolean("active"), rs.getString("updated_by"),
                ts(rs, "updated_at"), rs.getLong("version"));
    }

    private static Incident incident(ResultSet rs, int n) throws SQLException {
        long sv = rs.getLong("severity_version");
        Long severityVersion = rs.wasNull() ? null : sv;
        return new Incident(rs.getString("id"), rs.getString("facility_id"), Type.fromDb(rs.getString("incident_type")), rs.getBoolean("anonymous"), rs.getString("reported_by"), rs.getString("patient_id"),
                ts(rs, "occurred_at"), rs.getString("location"), rs.getString("description"), Status.fromDb(rs.getString("status")), rs.getString("severity_code"), severityVersion, rs.getString("triaged_by"),
                ts(rs, "triaged_at"), rs.getString("closed_by"), ts(rs, "closed_at"), rs.getString("closure_summary"), rs.getString("lessons"), rs.getString("lessons_shared_by"), ts(rs, "lessons_shared_at"),
                ts(rs, "created_at"), ts(rs, "updated_at"), rs.getLong("version"));
    }

    private static Capa capa(ResultSet rs, int n) throws SQLException {
        return new Capa(rs.getString("id"), rs.getString("incident_id"), CapaKind.fromDb(rs.getString("kind")), rs.getString("description"), rs.getString("owner_id"), rs.getDate("due_date").toLocalDate(),
                CapaStatus.fromDb(rs.getString("status")), rs.getString("completion_note"), ts(rs, "completed_at"), rs.getString("created_by"), ts(rs, "created_at"), ts(rs, "updated_at"), rs.getLong("version"));
    }

    @Override
    public List<SeverityLevel> severityLevels(String t) {
        return jdbc.query("select code, label_en, label_fr, rank, requires_rca, active, updated_by, updated_at, version from governance.quality_severity_level where tenant_id = ? order by rank, code limit 200",
                JdbcQualityRepository::level, t);
    }

    @Override
    public Optional<SeverityLevel> severityLevel(String t, String code, boolean forUpdate) {
        if (code == null) return Optional.empty();
        return jdbc.query("select code, label_en, label_fr, rank, requires_rca, active, updated_by, updated_at, version from governance.quality_severity_level where tenant_id = ? and code = ?"
                + (forUpdate ? " for update" : ""), JdbcQualityRepository::level, t, code).stream().findFirst();
    }

    @Override
    public void insertSeverityLevel(String t, SeverityLevel l) {
        jdbc.update("insert into governance.quality_severity_level (tenant_id, code, label_en, label_fr, rank, requires_rca, active, updated_by, updated_at, version) values (?,?,?,?,?,?,?,?,?,?)",
                t, l.code(), l.labelEn(), l.labelFr(), l.rank(), l.requiresRca(), l.active(), l.updatedBy(), ts(l.updatedAt()), l.version());
    }

    @Override
    public boolean updateSeverityLevel(String t, SeverityLevel n, long expected) {
        return jdbc.update("update governance.quality_severity_level set label_en = ?, label_fr = ?, rank = ?, requires_rca = ?, active = ?, updated_by = ?, updated_at = ?, version = ? where tenant_id = ? and code = ? and version = ?",
                n.labelEn(), n.labelFr(), n.rank(), n.requiresRca(), n.active(), n.updatedBy(), ts(n.updatedAt()), n.version(), t, n.code(), expected) == 1;
    }

    @Override
    public void insertSeverityHistory(String t, SeverityLevel l) {
        jdbc.update("insert into governance.quality_severity_level_history (tenant_id, code, version, label_en, label_fr, rank, requires_rca, active, changed_by, changed_at) values (?,?,?,?,?,?,?,?,?,?)",
                t, l.code(), l.version(), l.labelEn(), l.labelFr(), l.rank(), l.requiresRca(), l.active(), l.updatedBy(), ts(l.updatedAt()));
    }

    @Override
    public void insertIncident(String t, Incident i) {
        jdbc.update("insert into governance.quality_incident (tenant_id, " + INC + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, i.id(), i.facilityId(), i.type().db(), i.anonymous(), i.reportedBy(),
                i.patientId(), ts(i.occurredAt()), i.location(), i.description(), i.status().db(), i.severityCode(), i.severityVersion(), i.triagedBy(), ts(i.triagedAt()), i.closedBy(), ts(i.closedAt()),
                i.closureSummary(), i.lessons(), i.lessonsSharedBy(), ts(i.lessonsSharedAt()), ts(i.createdAt()), ts(i.updatedAt()), i.version());
    }

    @Override
    public Optional<Incident> findIncident(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + INC + " from governance.quality_incident where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcQualityRepository::incident, t, id).stream().findFirst();
    }

    @Override
    public boolean updateIncident(String t, Incident n, long expected) {
        return jdbc.update("update governance.quality_incident set status = ?, severity_code = ?, severity_version = ?, triaged_by = ?, triaged_at = ?, closed_by = ?, closed_at = ?, closure_summary = ?, lessons = ?, "
                        + "lessons_shared_by = ?, lessons_shared_at = ?, updated_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                n.status().db(), n.severityCode(), n.severityVersion(), n.triagedBy(), ts(n.triagedAt()), n.closedBy(), ts(n.closedAt()), n.closureSummary(), n.lessons(), n.lessonsSharedBy(),
                ts(n.lessonsSharedAt()), ts(n.updatedAt()), t, n.id(), expected) == 1;
    }

    @Override
    public Page pageIncidents(String t, Status status, Type type, Set<String> facilities, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + INC + " from governance.quality_incident where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        if (type != null) { sql.append(" and incident_type = ?"); args.add(type.db()); }
        if (!facilities.contains(TenantContext.ALL_FACILITIES)) {
            if (facilities.isEmpty()) sql.append(" and false");
            else { sql.append(" and facility_id in (").append(String.join(",", Collections.nCopies(facilities.size(), "?"))).append(")"); args.addAll(facilities); }
        }
        if (cursor != null && !cursor.isBlank()) {
            try {
                String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
                args.add(Timestamp.from(Instant.parse(c[0])));
                args.add(c[1]);
            } catch (RuntimeException e) {
                throw new Failure(Failure.Kind.INVALID, "invalid cursor");
            }
            sql.append(" and (created_at, id) < (?, ?)");
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Incident> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcQualityRepository::incident, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Incident last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.createdAt() + "|" + last.id()).getBytes());
        }
        return new Page(rows, next);
    }

    @Override
    public Optional<Rca> findRca(String t, String incidentId) {
        return jdbc.query("select incident_id, method, findings, root_causes, completed_by, completed_at, updated_at from governance.quality_rca where tenant_id = ? and incident_id = ?",
                (rs, n) -> new Rca(rs.getString("incident_id"), rs.getString("method"), rs.getString("findings"), rs.getString("root_causes"), rs.getString("completed_by"), ts(rs, "completed_at"), ts(rs, "updated_at")),
                t, incidentId).stream().findFirst();
    }

    @Override
    public void upsertRca(String t, Rca r) {
        jdbc.update("insert into governance.quality_rca (tenant_id, incident_id, method, findings, root_causes, completed_by, completed_at, updated_at) values (?,?,?,?,?,?,?,?) "
                + "on conflict (tenant_id, incident_id) do update set method = excluded.method, findings = excluded.findings, root_causes = excluded.root_causes, updated_at = excluded.updated_at",
                t, r.incidentId(), r.method(), r.findings(), r.rootCauses(), r.completedBy(), ts(r.completedAt()), ts(r.updatedAt()));
    }

    @Override
    public void insertCapa(String t, Capa c) {
        jdbc.update("insert into governance.quality_capa (tenant_id, " + CAPA + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, c.id(), c.incidentId(), c.kind().db(), c.description(), c.ownerId(),
                java.sql.Date.valueOf(c.dueDate()), c.status().db(), c.completionNote(), ts(c.completedAt()), c.createdBy(), ts(c.createdAt()), ts(c.updatedAt()), c.version());
    }

    @Override
    public Optional<Capa> findCapa(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + CAPA + " from governance.quality_capa where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcQualityRepository::capa, t, id).stream().findFirst();
    }

    @Override
    public boolean updateCapa(String t, Capa n, long expected) {
        return jdbc.update("update governance.quality_capa set status = ?, completion_note = ?, completed_at = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                n.status().db(), n.completionNote(), ts(n.completedAt()), ts(n.updatedAt()), n.version(), t, n.id(), expected) == 1;
    }

    @Override
    public List<Capa> capas(String t, String incidentId) {
        return jdbc.query("select " + CAPA + " from governance.quality_capa where tenant_id = ? and incident_id = ? order by created_at, id limit 500", JdbcQualityRepository::capa, t, incidentId);
    }

    @Override
    public int unfinishedCapas(String t, String incidentId) {
        Integer n = jdbc.queryForObject("select count(*) from governance.quality_capa where tenant_id = ? and incident_id = ? and status in ('open', 'in_progress')", Integer.class, t, incidentId);
        return n == null ? 0 : n;
    }
}
