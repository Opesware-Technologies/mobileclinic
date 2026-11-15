package com.opeshealth.outpatient_clinical.infrastructure.flow;

import static com.opeshealth.outpatient_clinical.infrastructure.flow.JdbcSupport.*;

import com.opeshealth.outpatient_clinical.application.flow.ReferralRepository;
import com.opeshealth.outpatient_clinical.domain.flow.Referral;
import com.opeshealth.outpatient_clinical.domain.flow.Referral.*;
import com.opeshealth.outpatient_clinical.domain.flow.SchedulingCatalogue.ExternalPhysician;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcReferralRepository implements ReferralRepository {
    private static final String R = "id, sending_facility_id, patient_id, external_physician_id, destination_facility_name, care_level, reason_text, transport_required, transport_details, status, counter_summary, counter_by, counter_at, created_by, created_at, updated_at, version";
    private static final String X = "id, display_name, specialty, organisation, phone, email, active, created_by, created_at, updated_at, version";
    private final JdbcTemplate jdbc;
    public JdbcReferralRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Referral mapR(ResultSet rs, int n) throws SQLException {
        String cl = rs.getString("care_level");
        return new Referral(rs.getString("id"), rs.getString("sending_facility_id"), rs.getString("patient_id"), rs.getString("external_physician_id"), rs.getString("destination_facility_name"),
                cl == null ? null : CareLevel.fromDb(cl), rs.getString("reason_text"), rs.getBoolean("transport_required"), rs.getString("transport_details"), Status.fromDb(rs.getString("status")),
                rs.getString("counter_summary"), rs.getString("counter_by"), inst(rs, "counter_at"), rs.getString("created_by"), inst(rs, "created_at"), inst(rs, "updated_at"), rs.getLong("version"), List.of());
    }
    private static ExternalPhysician mapX(ResultSet rs, int n) throws SQLException {
        return new ExternalPhysician(rs.getString("id"), rs.getString("display_name"), rs.getString("specialty"), rs.getString("organisation"), rs.getString("phone"), rs.getString("email"), rs.getBoolean("active"),
                rs.getString("created_by"), inst(rs, "created_at"), inst(rs, "updated_at"), rs.getLong("version"));
    }
    @Override public void insertPhysician(String t, ExternalPhysician p) {
        jdbc.update("insert into outpatient_clinical.external_physician (tenant_id, " + X + ") values (?,?,?,?,?,?,?,?,?,?,?,?)", t, p.id(), p.displayName(), p.specialty(), p.organisation(), p.phone(), p.email(), p.active(), p.createdBy(), ts(p.createdAt()), ts(p.updatedAt()), p.version());
    }
    @Override public Optional<ExternalPhysician> findPhysician(String t, String id) { return jdbc.query("select " + X + " from outpatient_clinical.external_physician where tenant_id = ? and id = ?", JdbcReferralRepository::mapX, t, id).stream().findFirst(); }
    @Override public boolean updatePhysician(String t, ExternalPhysician p, long expected) {
        return jdbc.update("update outpatient_clinical.external_physician set display_name = ?, specialty = ?, organisation = ?, phone = ?, email = ?, active = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                p.displayName(), p.specialty(), p.organisation(), p.phone(), p.email(), p.active(), ts(p.updatedAt()), p.version(), t, p.id(), expected) == 1;
    }
    @Override public Page<ExternalPhysician> physicians(String t, String prefix, boolean activeOnly, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + X + " from outpatient_clinical.external_physician where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (prefix != null && !prefix.isBlank()) { sql.append(" and lower(display_name) like ? escape '\\'"); args.add(prefix.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"); }
        if (activeOnly) sql.append(" and active");
        if (cursor != null && !cursor.isBlank()) {
            try { String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2); sql.append(" and (lower(display_name), id) > (?, ?)"); args.add(c[0]); args.add(c[1]); }
            catch (RuntimeException e) { throw new Failure(Failure.Kind.INVALID, "invalid cursor"); }
        }
        sql.append(" order by lower(display_name), id limit ?");
        args.add(limit + 1);
        List<ExternalPhysician> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcReferralRepository::mapX, args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); ExternalPhysician l = rows.get(rows.size() - 1); next = Base64.getUrlEncoder().withoutPadding().encodeToString((l.displayName().toLowerCase() + "|" + l.id()).getBytes()); }
        return new Page<>(rows, next);
    }
    @Override public void insert(String t, Referral r, Event first) {
        jdbc.update("insert into outpatient_clinical.referral (tenant_id, " + R + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, r.id(), r.sendingFacilityId(), r.patientId(), r.externalPhysicianId(), r.destinationFacilityName(),
                r.careLevel() == null ? null : r.careLevel().db(), r.reasonText(), r.transportRequired(), r.transportDetails(), r.status().db(), r.counterSummary(), r.counterBy(), ts(r.counterAt()), r.createdBy(), ts(r.createdAt()), ts(r.updatedAt()), r.version());
        event(t, r.id(), first);
    }
    private void event(String t, String id, Event e) {
        jdbc.update("insert into outpatient_clinical.referral_event (tenant_id, referral_id, seq, from_status, to_status, actor_id, at, note) values (?,?,?,?,?,?,?,?)", t, id, e.seq(), e.fromStatus(), e.toStatus(), e.actorId(), ts(e.at()), e.note());
    }
    @Override public Optional<Referral> find(String t, String id) {
        return jdbc.query("select " + R + " from outpatient_clinical.referral where tenant_id = ? and id = ?", JdbcReferralRepository::mapR, t, id).stream().findFirst().map(r -> r.withHistory(
                jdbc.query("select seq, from_status, to_status, actor_id, at, note from outpatient_clinical.referral_event where tenant_id = ? and referral_id = ? order by seq",
                        (rs, n) -> new Event(rs.getInt("seq"), rs.getString("from_status"), rs.getString("to_status"), rs.getString("actor_id"), inst(rs, "at"), rs.getString("note")), t, id)));
    }
    @Override public boolean update(String t, Referral r, long expected, Event e) {
        boolean ok = jdbc.update("update outpatient_clinical.referral set status = ?, counter_summary = ?, counter_by = ?, counter_at = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                r.status().db(), r.counterSummary(), r.counterBy(), ts(r.counterAt()), ts(r.updatedAt()), r.version(), t, r.id(), expected) == 1;
        if (ok) event(t, r.id(), e);
        return ok;
    }
    @Override public Page<Referral> page(String t, Filter f, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + R + " from outpatient_clinical.referral where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (f.patientId() != null) { sql.append(" and patient_id = ?"); args.add(f.patientId()); }
        if (f.status() != null) { sql.append(" and status = ?"); args.add(f.status().db()); }
        scope(sql, args, scope, "sending_facility_id");
        after(sql, args, cursor, "created_at", true);
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Referral> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcReferralRepository::mapR, args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); Referral l = rows.get(rows.size() - 1); next = cursor(l.createdAt(), l.id()); }
        return new Page<>(rows, next);
    }
    @Override public List<Referral> open(String t, Set<String> scope, int limit) {
        StringBuilder sql = new StringBuilder("select " + R + " from outpatient_clinical.referral where tenant_id = ? and status <> 'closed'");
        List<Object> args = new ArrayList<>(List.of(t));
        scope(sql, args, scope, "sending_facility_id");
        sql.append(" order by created_at, id limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), JdbcReferralRepository::mapR, args.toArray());
    }
}
