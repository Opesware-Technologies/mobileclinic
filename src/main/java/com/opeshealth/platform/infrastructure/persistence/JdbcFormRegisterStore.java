package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.forms.FormRegister.*;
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
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** JdbcTemplate adapter of the generic form register (D500); the table name comes only from a module's constant {@link Spec}. */
public class JdbcFormRegisterStore implements Store {
    private static final Pattern TABLE = Pattern.compile("[a-z_]+\\.[a-z_]+");
    private static final String COLS = "id, facility_id, patient_id, form_type, form_version, stage, answers::text as answers, notes, signatories::text as signatories, signed_by_actor, signed_at, "
            + "withdrawn_by_actor, withdrawn_at, created_by_actor, created_at, updated_at, version";
    private final JdbcTemplate jdbc;
    private final JsonMapper mapper = JsonMapper.builder().build();

    public JdbcFormRegisterStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static String table(Spec s) {
        if (!TABLE.matcher(s.table()).matches()) throw new IllegalArgumentException("bad table name");
        return s.table();
    }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant inst(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }

    private FormRecord map(ResultSet rs, int n) throws SQLException {
        List<Signatory> sig = mapper.readValue(rs.getString("signatories"), new TypeReference<List<Signatory>>() {});
        return new FormRecord(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("form_type"), rs.getString("form_version"), rs.getString("stage"),
                rs.getString("answers"), rs.getString("notes"), sig, rs.getString("signed_by_actor"), inst(rs, "signed_at"), rs.getString("withdrawn_by_actor"), inst(rs, "withdrawn_at"),
                rs.getString("created_by_actor"), inst(rs, "created_at"), inst(rs, "updated_at"), rs.getLong("version"));
    }

    @Override
    public void insert(Spec s, String t, FormRecord r) {
        jdbc.update("insert into " + table(s) + " (tenant_id, id, facility_id, patient_id, form_type, form_version, stage, answers, notes, signatories, signed_by_actor, signed_at, withdrawn_by_actor, withdrawn_at, "
                        + "created_by_actor, created_at, updated_at, version) values (?,?,?,?,?,?,?,?::jsonb,?,?::jsonb,?,?,?,?,?,?,?,?)",
                t, r.id(), r.facilityId(), r.patientId(), r.formType(), r.formVersion(), r.stage(), r.answersJson(), r.notes(), mapper.writeValueAsString(r.signatories()),
                r.signedByActor(), ts(r.signedAt()), r.withdrawnByActor(), ts(r.withdrawnAt()), r.createdByActor(), ts(r.createdAt()), ts(r.updatedAt()), r.version());
    }

    @Override
    public Optional<FormRecord> find(Spec s, String t, String id) {
        return jdbc.query("select " + COLS + " from " + table(s) + " where tenant_id = ? and id = ?", this::map, t, id).stream().findFirst();
    }

    @Override
    public boolean update(Spec s, String t, FormRecord r, long expected) {
        return jdbc.update("update " + table(s) + " set stage = ?, answers = ?::jsonb, notes = ?, signatories = ?::jsonb, signed_by_actor = ?, signed_at = ?, withdrawn_by_actor = ?, withdrawn_at = ?, "
                        + "updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                r.stage(), r.answersJson(), r.notes(), mapper.writeValueAsString(r.signatories()), r.signedByActor(), ts(r.signedAt()), r.withdrawnByActor(), ts(r.withdrawnAt()),
                ts(r.updatedAt()), r.version(), t, r.id(), expected) == 1;
    }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    @Override
    public Page page(Spec s, String t, Filter f, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from " + table(s) + " where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (f.patientId() != null) { sql.append(" and patient_id = ?"); args.add(f.patientId()); }
        if (f.formType() != null) { sql.append(" and form_type = ?"); args.add(f.formType()); }
        if (f.stage() != null) { sql.append(" and stage = ?"); args.add(f.stage()); }
        scope(sql, args, facilityScope);
        if (cursor != null && !cursor.isBlank()) {
            String[] c;
            try {
                c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
                args.add(Timestamp.from(Instant.parse(c[0])));
                args.add(c[1]);
            } catch (RuntimeException e) {
                throw new Failure(Failure.Kind.INVALID, "invalid cursor");
            }
            sql.append(" and (created_at, id) < (?, ?)");
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<FormRecord> rows = new ArrayList<>(jdbc.query(sql.toString(), this::map, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            FormRecord last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.createdAt() + "|" + last.id()).getBytes());
        }
        return new Page(rows, next);
    }

    @Override
    public List<Count> counts(Spec s, String t, Set<String> facilityScope) {
        StringBuilder sql = new StringBuilder("select form_type, stage, count(*) as n from " + table(s) + " where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        scope(sql, args, facilityScope);
        sql.append(" group by form_type, stage order by form_type, stage");
        return jdbc.query(sql.toString(), (rs, n) -> new Count(rs.getString("form_type"), rs.getString("stage"), rs.getLong("n")), args.toArray());
    }

    @Override
    public void publish(TenantContext ctx, String facilityId, String aggregateType, String aggregateId, String eventType, String payloadJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                java.util.UUID.randomUUID(), ctx.tenantId(), facilityId, aggregateType, aggregateId, eventType, payloadJson);
    }
}
