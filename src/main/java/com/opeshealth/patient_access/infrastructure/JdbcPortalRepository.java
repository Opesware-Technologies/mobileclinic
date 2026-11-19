package com.opeshealth.patient_access.infrastructure;

import com.opeshealth.patient_access.application.Paged;
import com.opeshealth.patient_access.application.PortalRepository;
import com.opeshealth.patient_access.domain.PortalLink;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** JdbcTemplate adapter; every statement filters by tenant explicitly AND runs under RLS. */
public class JdbcPortalRepository implements PortalRepository {
    private static final String COLS = "id, patient_id, account_id, status, linked_by, linked_at, revoked_by, revoked_at, relationship, scopes, valid_until";
    private static final RowMapper<PortalLink> MAP = (rs, i) -> new PortalLink(rs.getString("id"), rs.getString("patient_id"), rs.getString("account_id"), PortalLink.Status.fromDb(rs.getString("status")),
            rs.getString("linked_by"), rs.getTimestamp("linked_at").toInstant(), rs.getString("revoked_by"), rs.getTimestamp("revoked_at") == null ? null : rs.getTimestamp("revoked_at").toInstant(),
            PortalLink.Relationship.fromDb(rs.getString("relationship")), rs.getString("scopes") == null ? null : java.util.Set.of(rs.getString("scopes").split(",")),
            rs.getTimestamp("valid_until") == null ? null : rs.getTimestamp("valid_until").toInstant());
    private final JdbcTemplate jdbc;

    public JdbcPortalRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void insert(String t, PortalLink l) {
        jdbc.update("insert into patient_access.patient_portal_link (tenant_id, id, patient_id, account_id, status, linked_by, linked_at, relationship, scopes, valid_until) values (?,?,?,?,?,?,?,?,?,?)",
                t, l.id(), l.patientId(), l.accountId(), l.status().db(), l.linkedBy(), Timestamp.from(l.linkedAt()), l.relationship().db(),
                l.scopes() == null ? null : String.join(",", new java.util.TreeSet<>(l.scopes())), l.validUntil() == null ? null : Timestamp.from(l.validUntil()));
    }

    @Override
    public Optional<PortalLink> find(String t, String id) {
        return jdbc.query("select " + COLS + " from patient_access.patient_portal_link where tenant_id = ? and id = ?", MAP, t, id).stream().findFirst();
    }

    @Override
    public Optional<PortalLink> findActive(String t, String accountId, String patientId) {
        return jdbc.query("select " + COLS + " from patient_access.patient_portal_link where tenant_id = ? and account_id = ? and patient_id = ? and status = 'active'", MAP, t, accountId, patientId).stream().findFirst();
    }

    @Override
    public boolean revoke(String t, String id, String by, Instant at) { return revoke(t, id, by, at, "admin"); }

    @Override
    public boolean revoke(String t, String id, String by, Instant at, String reason) {
        return jdbc.update("update patient_access.patient_portal_link set status = 'revoked', revoked_by = ?, revoked_at = ?, revoked_reason = ? where tenant_id = ? and id = ? and status = 'active'",
                by, Timestamp.from(at), reason, t, id) > 0;
    }

    @Override
    public Optional<PortalLink> findUsable(String t, String accountId, String patientId, Instant now) {
        return jdbc.query("select " + COLS + " from patient_access.patient_portal_link where tenant_id = ? and account_id = ? and patient_id = ? and status = 'active' and (valid_until is null or valid_until > ?)",
                MAP, t, accountId, patientId, Timestamp.from(now)).stream().findFirst();
    }

    @Override
    public List<String> usablePatientIds(String t, String accountId, Instant now) {
        return jdbc.queryForList("select patient_id from patient_access.patient_portal_link where tenant_id = ? and account_id = ? and status = 'active' and (valid_until is null or valid_until > ?) order by linked_at, id",
                String.class, t, accountId, Timestamp.from(now));
    }

    @Override
    public List<PortalLink> forPatient(String t, String patientId, int limit) {
        return jdbc.query("select " + COLS + " from patient_access.patient_portal_link where tenant_id = ? and patient_id = ? order by linked_at desc, id desc limit ?", MAP, t, patientId, limit);
    }

    @Override
    public Optional<Integer> ageOfMajority(String t) {
        return jdbc.queryForList("select age_of_majority from patient_access.portal_policy where tenant_id = ?", Integer.class, t).stream().findFirst();
    }

    @Override
    public void setAgeOfMajority(String t, int age, String by, Instant at) {
        jdbc.update("insert into patient_access.portal_policy (tenant_id, age_of_majority, changed_by, changed_at) values (?,?,?,?) "
                + "on conflict (tenant_id) do update set age_of_majority = excluded.age_of_majority, changed_by = excluded.changed_by, changed_at = excluded.changed_at", t, age, by, Timestamp.from(at));
    }

    @Override
    public Paged<PortalLink> list(String t, String patientId, String accountId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from patient_access.patient_portal_link where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (accountId != null) { sql.append(" and account_id = ?"); args.add(accountId); }
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (linked_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by linked_at desc, id desc limit ?");
        args.add(limit + 1);
        List<PortalLink> rows = new ArrayList<>(jdbc.query(sql.toString(), MAP, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            PortalLink last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.linkedAt() + "|" + last.id()).getBytes());
        }
        return new Paged<>(rows, next);
    }

    @Override
    public List<String> linkedPatientIds(String t, String accountId) {
        return jdbc.queryForList("select patient_id from patient_access.patient_portal_link where tenant_id = ? and account_id = ? and status = 'active' order by linked_at, id", String.class, t, accountId);
    }

    @Override
    public boolean isLinked(String t, String accountId, String patientId) {
        return findActive(t, accountId, patientId).isPresent();
    }
}
