package com.opeshealth.specialties.infrastructure.oncology;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.application.SpecialtiesException;
import com.opeshealth.specialties.application.SpecialtiesRepository.Page;
import com.opeshealth.specialties.application.oncology.OncologyReferenceRepository;
import com.opeshealth.specialties.domain.oncology.OncologyReference.Rule;
import com.opeshealth.specialties.domain.oncology.OncologyReference.Term;
import java.nio.charset.StandardCharsets;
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
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

public class JdbcOncologyReferenceRepository implements OncologyReferenceRepository {
    private static final String SET = "id, kind, site_code, staging_system, edition, source, row_count, active, imported_by, imported_at";
    private static final String STG = "id, facility_id, patient_id, reference_set_id, staging_system, edition, site_code, basis, t, n, m, stage_group, icdo_topography, icdo_morphology, staged_on, note, recorded_by, created_at";
    private static final String AE = "id, facility_id, patient_id, reference_set_id, edition, term_code, term_name, grade, onset_date, note, recorded_by, created_at";
    private final JdbcTemplate jdbc;

    public JdbcOncologyReferenceRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static RefSet set(ResultSet rs, int n) throws SQLException {
        return new RefSet(rs.getString("id"), rs.getString("kind"), rs.getString("site_code"), rs.getString("staging_system"), rs.getString("edition"), rs.getString("source"), rs.getInt("row_count"),
                rs.getBoolean("active"), rs.getString("imported_by"), rs.getTimestamp("imported_at").toInstant());
    }

    private static Staging staging(ResultSet rs, int n) throws SQLException {
        return new Staging(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("reference_set_id"), rs.getString("staging_system"), rs.getString("edition"),
                rs.getString("site_code"), rs.getString("basis"), rs.getString("t"), rs.getString("n"), rs.getString("m"), rs.getString("stage_group"), rs.getString("icdo_topography"),
                rs.getString("icdo_morphology"), rs.getDate("staged_on").toLocalDate(), rs.getString("note"), rs.getString("recorded_by"), rs.getTimestamp("created_at").toInstant());
    }

    private static AdverseEvent ae(ResultSet rs, int n) throws SQLException {
        return new AdverseEvent(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("reference_set_id"), rs.getString("edition"), rs.getString("term_code"),
                rs.getString("term_name"), rs.getInt("grade"), rs.getDate("onset_date").toLocalDate(), rs.getString("note"), rs.getString("recorded_by"), rs.getTimestamp("created_at").toInstant());
    }

    private static Term term(ResultSet rs, int n) throws SQLException {
        List<Integer> grades = new ArrayList<>();
        for (String g : rs.getString("grades").split(",")) grades.add(Integer.parseInt(g));
        return new Term(rs.getString("code"), rs.getString("name"), rs.getString("soc"), grades);
    }

    @Override
    public void insertSet(String t, RefSet s) {
        jdbc.update("insert into specialties.oncology_reference_set (tenant_id, " + SET + ") values (?,?,?,?,?,?,?,?,?,?,?)", t, s.id(), s.kind(), s.siteCode(), s.stagingSystem(), s.edition(), s.source(),
                s.rowCount(), s.active(), s.importedBy(), Timestamp.from(s.importedAt()));
    }

    @Override
    public void deactivateOthers(String t, String kind, String siteCode, String stagingSystem) {
        jdbc.update("update specialties.oncology_reference_set set active = false where tenant_id = ? and kind = ? and active and coalesce(site_code, '') = coalesce(?, '') and coalesce(staging_system, '') = coalesce(?, '')",
                t, kind, siteCode, stagingSystem);
    }

    @Override
    public void insertRules(String t, String setId, List<Rule> rules) {
        jdbc.batchUpdate("insert into specialties.oncology_tnm_rule (tenant_id, set_id, seq, t, n, m, stage_group) values (?,?,?,?,?,?,?)", rules, 500,
                (ps, r) -> { ps.setString(1, t); ps.setString(2, setId); ps.setInt(3, r.seq()); ps.setString(4, r.t()); ps.setString(5, r.n()); ps.setString(6, r.m()); ps.setString(7, r.stageGroup()); });
    }

    @Override
    public void insertTerms(String t, String setId, List<Term> terms) {
        jdbc.batchUpdate("insert into specialties.oncology_ctcae_term (tenant_id, set_id, code, name, soc, grades) values (?,?,?,?,?,?)", terms, 500,
                (ps, x) -> { ps.setString(1, t); ps.setString(2, setId); ps.setString(3, x.code()); ps.setString(4, x.name()); ps.setString(5, x.soc());
                             ps.setString(6, String.join(",", x.grades().stream().map(String::valueOf).toList())); });
    }

    @Override
    public Optional<RefSet> findReference(String t, String id) {
        return jdbc.query("select " + SET + " from specialties.oncology_reference_set where tenant_id = ? and id = ?", JdbcOncologyReferenceRepository::set, t, id).stream().findFirst();
    }

    @Override
    public List<RefSet> listSets(String t, String kind, int limit) {
        StringBuilder sql = new StringBuilder("select " + SET + " from specialties.oncology_reference_set where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (kind != null) { sql.append(" and kind = ?"); args.add(kind); }
        sql.append(" order by imported_at desc, id desc limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), JdbcOncologyReferenceRepository::set, args.toArray());
    }

    @Override
    public List<Rule> rules(String t, String setId) {
        return jdbc.query("select seq, t, n, m, stage_group from specialties.oncology_tnm_rule where tenant_id = ? and set_id = ? order by seq",
                (rs, i) -> new Rule(rs.getInt("seq"), rs.getString("t"), rs.getString("n"), rs.getString("m"), rs.getString("stage_group")), t, setId);
    }

    @Override
    public Optional<Term> term(String t, String setId, String code) {
        return jdbc.query("select code, name, soc, grades from specialties.oncology_ctcae_term where tenant_id = ? and set_id = ? and code = ?", JdbcOncologyReferenceRepository::term, t, setId, code).stream().findFirst();
    }

    @Override
    public Page<Term> pageTerms(String t, String setId, String query, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select code, name, soc, grades from specialties.oncology_ctcae_term where tenant_id = ? and set_id = ?");
        List<Object> args = new ArrayList<>(List.of(t, setId));
        if (query != null) {
            sql.append(" and (lower(name) like ? escape '\\' or lower(code) like ? escape '\\')");
            String like = "%" + query.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            args.add(like); args.add(like);
        }
        if (cursor != null && !cursor.isBlank()) {
            sql.append(" and code > ?");
            args.add(decode(cursor));
        }
        sql.append(" order by code limit ?");
        args.add(limit + 1);
        List<Term> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcOncologyReferenceRepository::term, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            next = Base64.getUrlEncoder().withoutPadding().encodeToString(rows.get(rows.size() - 1).code().getBytes(StandardCharsets.UTF_8));
        }
        return new Page<>(rows, next);
    }

    @Override
    public void insertStaging(String t, Staging s) {
        jdbc.update("insert into specialties.oncology_staging (tenant_id, " + STG + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, s.id(), s.facilityId(), s.patientId(), s.referenceSetId(), s.stagingSystem(),
                s.edition(), s.siteCode(), s.basis(), s.t(), s.n(), s.m(), s.stageGroup(), s.icdoTopography(), s.icdoMorphology(), java.sql.Date.valueOf(s.stagedOn()), s.note(), s.recordedBy(), Timestamp.from(s.createdAt()));
    }

    @Override
    public Optional<Staging> findStaging(String t, String id) {
        return jdbc.query("select " + STG + " from specialties.oncology_staging where tenant_id = ? and id = ?", JdbcOncologyReferenceRepository::staging, t, id).stream().findFirst();
    }

    @Override
    public Page<Staging> pageStaging(String t, String patientId, Set<String> facilities, String cursor, int limit) {
        return page("specialties.oncology_staging", STG, JdbcOncologyReferenceRepository::staging, Staging::createdAt, Staging::id, t, patientId, facilities, cursor, limit);
    }

    @Override
    public void insertAdverseEvent(String t, AdverseEvent e) {
        jdbc.update("insert into specialties.oncology_adverse_event (tenant_id, " + AE + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?)", t, e.id(), e.facilityId(), e.patientId(), e.referenceSetId(), e.edition(), e.termCode(),
                e.termName(), e.grade(), java.sql.Date.valueOf(e.onsetDate()), e.note(), e.recordedBy(), Timestamp.from(e.createdAt()));
    }

    @Override
    public Optional<AdverseEvent> findAdverseEvent(String t, String id) {
        return jdbc.query("select " + AE + " from specialties.oncology_adverse_event where tenant_id = ? and id = ?", JdbcOncologyReferenceRepository::ae, t, id).stream().findFirst();
    }

    @Override
    public Page<AdverseEvent> pageAdverseEvents(String t, String patientId, Set<String> facilities, String cursor, int limit) {
        return page("specialties.oncology_adverse_event", AE, JdbcOncologyReferenceRepository::ae, AdverseEvent::createdAt, AdverseEvent::id, t, patientId, facilities, cursor, limit);
    }

    private <T> Page<T> page(String table, String cols, RowMapper<T> mapper, Function<T, Instant> created, Function<T, String> id, String t, String patientId, Set<String> facilities, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + cols + " from " + table + " where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (!facilities.contains(TenantContext.ALL_FACILITIES)) {
            if (facilities.isEmpty()) sql.append(" and false");
            else { sql.append(" and facility_id in (").append(String.join(",", Collections.nCopies(facilities.size(), "?"))).append(")"); args.addAll(facilities); }
        }
        if (cursor != null && !cursor.isBlank()) {
            String[] c = decode(cursor).split("\\|", 2);
            if (c.length != 2) throw new SpecialtiesException(SpecialtiesException.Kind.INVALID, "invalid cursor");
            try { args.add(Timestamp.from(Instant.parse(c[0]))); } catch (RuntimeException e) { throw new SpecialtiesException(SpecialtiesException.Kind.INVALID, "invalid cursor"); }
            args.add(c[1]);
            sql.append(" and (created_at, id) < (?, ?)");
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<T> rows = new ArrayList<>(jdbc.query(sql.toString(), mapper, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            T last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((created.apply(last) + "|" + id.apply(last)).getBytes(StandardCharsets.UTF_8));
        }
        return new Page<>(rows, next);
    }

    private static String decode(String cursor) {
        try { return new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8); }
        catch (IllegalArgumentException e) { throw new SpecialtiesException(SpecialtiesException.Kind.INVALID, "invalid cursor"); }
    }
}
