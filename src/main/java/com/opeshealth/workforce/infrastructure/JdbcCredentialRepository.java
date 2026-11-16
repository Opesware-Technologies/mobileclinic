package com.opeshealth.workforce.infrastructure;

import com.opeshealth.workforce.application.CredentialRepository;
import com.opeshealth.workforce.application.WorkforceRepository.Page;
import com.opeshealth.workforce.domain.Credentials.Credential;
import com.opeshealth.workforce.domain.Credentials.Status;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

public class JdbcCredentialRepository implements CredentialRepository {
    private static final String COLS = "id, facility_id, staff_id, kind, number, issuer, issued_on, expires_on, status, note, created_by, created_at, updated_at, version";
    private static final RowMapper<Credential> MAP = (r, i) -> new Credential(r.getString("id"), r.getString("facility_id"), r.getString("staff_id"), r.getString("kind"), r.getString("number"), r.getString("issuer"),
            r.getObject("issued_on", LocalDate.class), r.getObject("expires_on", LocalDate.class), Status.fromDb(r.getString("status")), r.getString("note"), r.getString("created_by"),
            r.getTimestamp("created_at").toInstant(), r.getTimestamp("updated_at").toInstant(), r.getLong("version"));
    private final JdbcTemplate jdbc;

    public JdbcCredentialRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void insert(String t, Credential c) {
        jdbc.update("insert into workforce.staff_credential (tenant_id, " + COLS + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, c.id(), c.facilityId(), c.staffId(), c.kind(), c.number(), c.issuer(), c.issuedOn(), c.expiresOn(),
                c.status().db(), c.note(), c.createdBy(), Timestamp.from(c.createdAt()), Timestamp.from(c.updatedAt()), c.version());
    }

    @Override
    public Optional<Credential> find(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + COLS + " from workforce.staff_credential where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), MAP, t, id).stream().findFirst();
    }

    @Override
    public boolean save(String t, Credential b, Credential a) {
        return jdbc.update("update workforce.staff_credential set status = ?, expires_on = ?, note = ?, updated_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                a.status().db(), a.expiresOn(), a.note(), Timestamp.from(a.updatedAt()), t, b.id(), b.version()) == 1;
    }

    @Override
    public Page<Credential> list(String t, String staffId, Status status, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from workforce.staff_credential where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (staffId != null) { sql.append(" and staff_id = ?"); args.add(staffId); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        scope(sql, args, scope);
        if (cursor != null) { sql.append(" and id > ?"); args.add(cursor); }
        sql.append(" order by id limit ?"); args.add(limit + 1);
        return page(jdbc.query(sql.toString(), MAP, args.toArray()), limit);
    }

    @Override
    public Page<Credential> expiring(String t, LocalDate until, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from workforce.staff_credential where tenant_id = ? and status = 'active' and expires_on is not null");
        List<Object> args = new ArrayList<>(List.of(t));
        if (until != null) { sql.append(" and expires_on <= ?"); args.add(until); }
        scope(sql, args, scope);
        if (cursor != null) {   // cursor = "<expires_on>|<id>"
            String[] p = cursor.split("\\|", 2);
            sql.append(" and (expires_on, id) > (?::date, ?)"); args.add(p[0]); args.add(p.length > 1 ? p[1] : "");
        }
        sql.append(" order by expires_on, id limit ?"); args.add(limit + 1);
        List<Credential> rows = jdbc.query(sql.toString(), MAP, args.toArray());
        boolean more = rows.size() > limit;
        List<Credential> items = more ? rows.subList(0, limit) : rows;
        return new Page<>(items, more ? items.get(items.size() - 1).expiresOn() + "|" + items.get(items.size() - 1).id() : null);
    }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope == null || scope.contains("*")) return;
        sql.append(" and (facility_id is null or facility_id = any (?))");
        args.add(scope.toArray(new String[0]));
    }

    private static Page<Credential> page(List<Credential> rows, int limit) {
        boolean more = rows.size() > limit;
        List<Credential> items = more ? rows.subList(0, limit) : rows;
        return new Page<>(items, more ? items.get(items.size() - 1).id() : null);
    }
}
