package com.opeshealth.care_plans.infrastructure;

import com.opeshealth.care_plans.application.CarePlanException;
import com.opeshealth.care_plans.application.CarePlanModels.*;
import com.opeshealth.care_plans.application.CarePlanPorts.Store;
import com.opeshealth.care_plans.domain.CarePlans.Check;
import com.opeshealth.care_plans.domain.CarePlans.DayRule;
import com.opeshealth.care_plans.domain.CarePlans.Definition;
import com.opeshealth.care_plans.domain.CarePlans.Education;
import com.opeshealth.care_plans.domain.CarePlans.EscalationStep;
import com.opeshealth.platform.domain.TenantContext;
import java.math.BigDecimal;
import java.sql.Array;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** JdbcTemplate adapter; every statement filters by tenant explicitly AND runs under forced RLS (opes_app is NOBYPASSRLS). */
public class JdbcCarePlanStore implements Store {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final JdbcTemplate jdbc;

    public JdbcCarePlanStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    // ------------------------------------------------------------------------------------------------ helpers
    private static Instant inst(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }
    private static LocalDate date(ResultSet rs, String c) throws SQLException { Date d = rs.getDate(c); return d == null ? null : d.toLocalDate(); }
    private static Integer intOrNull(ResultSet rs, String c) throws SQLException { int v = rs.getInt(c); return rs.wasNull() ? null : v; }
    private static Long longOrNull(ResultSet rs, String c) throws SQLException { long v = rs.getLong(c); return rs.wasNull() ? null : v; }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Date sql(LocalDate d) { return d == null ? null : Date.valueOf(d); }

    private static String cursor(Instant at, String id) { return Base64.getUrlEncoder().withoutPadding().encodeToString((at + "|" + id).getBytes()); }
    private static void keyset(StringBuilder sql, List<Object> args, String cursor) {
        if (cursor == null || cursor.isBlank()) return;
        try {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (created_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        } catch (RuntimeException e) {
            throw new CarePlanException(CarePlanException.Kind.INVALID, "invalid cursor");
        }
    }
    private static <T> Page<T> page(List<T> rows, int limit, Function<T, String> cur) {
        if (rows.size() <= limit) return new Page<>(rows, null);
        List<T> items = new ArrayList<>(rows.subList(0, limit));
        return new Page<>(items, cur.apply(items.get(items.size() - 1)));
    }
    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope, String col) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and 1 = 0"); return; }
        sql.append(" and ").append(col).append(" in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append(")");
        args.addAll(scope);
    }

    // ------------------------------------------------------------------------------------------------ JSON
    static String definitionJson(Definition d) {
        ObjectNode n = JSON.createObjectNode();
        n.putObject("cadence").put("kind", d.cadenceKind()).put("value", d.cadenceValue());
        if (d.durationMonths() == null) n.putNull("durationMonths"); else n.put("durationMonths", d.durationMonths());
        n.put("monthlyReview", d.monthlyReview());
        if (d.refillEveryDays() == null) n.putNull("refillEveryDays"); else n.put("refillEveryDays", d.refillEveryDays());
        n.put("allowPatientChat", d.allowPatientChat());
        ArrayNode ed = n.putArray("education");
        for (Education e : d.education()) ed.addObject().put("titleEn", e.titleEn()).put("titleFr", e.titleFr()).put("bodyEn", e.bodyEn()).put("bodyFr", e.bodyFr());
        return n.toString();
    }
    static Definition definition(String s) {
        JsonNode n = JSON.readTree(s);
        List<Education> ed = new ArrayList<>();
        for (JsonNode e : n.path("education")) ed.add(new Education(txt(e, "titleEn"), txt(e, "titleFr"), txt(e, "bodyEn"), txt(e, "bodyFr")));
        return new Definition(n.path("cadence").path("kind").asString(), n.path("cadence").path("value").asInt(), n.path("durationMonths").isNull() ? null : n.path("durationMonths").asInt(),
                n.path("monthlyReview").asBoolean(), n.path("refillEveryDays").isNull() || n.path("refillEveryDays").isMissingNode() ? null : n.path("refillEveryDays").asInt(), n.path("allowPatientChat").asBoolean(), ed);
    }
    private static String txt(JsonNode n, String f) { JsonNode v = n.get(f); return v == null || v.isNull() ? null : v.asString(); }
    private static BigDecimal dec(JsonNode n, String f) { JsonNode v = n.get(f); return v == null || v.isNull() ? null : new BigDecimal(v.asString()); }
    static String checksJson(List<Check> cs) {
        ArrayNode a = JSON.createArrayNode();
        for (Check c : cs) a.addObject().put("code", c.code()).put("labelEn", c.labelEn()).put("labelFr", c.labelFr()).put("kind", c.kind()).put("unit", c.unit()).put("source", c.source())
                .put("targetLow", c.targetLow() == null ? null : c.targetLow().toPlainString()).put("targetHigh", c.targetHigh() == null ? null : c.targetHigh().toPlainString()).put("targetNote", c.targetNote());
        return a.toString();
    }
    static List<Check> checks(String s) {
        List<Check> out = new ArrayList<>();
        for (JsonNode c : JSON.readTree(s)) out.add(new Check(txt(c, "code"), txt(c, "labelEn"), txt(c, "labelFr"), txt(c, "kind"), txt(c, "unit"), txt(c, "source"), dec(c, "targetLow"), dec(c, "targetHigh"), txt(c, "targetNote")));
        return out;
    }
    static String stepsJson(List<EscalationStep> st) {
        if (st == null) return null;
        ArrayNode a = JSON.createArrayNode();
        for (EscalationStep s : st) a.addObject().put("afterDays", s.afterDays()).put("action", s.action());
        return a.toString();
    }
    static List<EscalationStep> steps(String s) {
        if (s == null) return null;
        List<EscalationStep> out = new ArrayList<>();
        for (JsonNode n : JSON.readTree(s)) out.add(new EscalationStep(n.path("afterDays").asInt(), n.path("action").asString()));
        return out;
    }
    static String ruleJson(DayRule r) {
        if (r == null) return null;
        ObjectNode n = JSON.createObjectNode();
        n.put("weekday", r.weekday() == null ? null : r.weekday().name()).put("monthDay", r.monthDay()).put("time", r.time().toString()).put("timeZone", r.timeZone());
        return n.toString();
    }
    static DayRule rule(String s) {
        if (s == null) return null;
        JsonNode n = JSON.readTree(s);
        String wd = txt(n, "weekday");
        return new DayRule(wd == null ? null : DayOfWeek.valueOf(wd), n.path("monthDay").isNull() || n.path("monthDay").isMissingNode() ? null : n.path("monthDay").asInt(), LocalTime.parse(txt(n, "time")), txt(n, "timeZone"));
    }

    // ------------------------------------------------------------------------------------------------ templates
    private static final String T = "id, code, name_en, name_fr, condition_tag, visibility, status, current_version_no, published_version_no, published_by, published_at, created_by, created_at, version";
    private static final RowMapper<Template> TM = (rs, i) -> new Template(rs.getString("id"), rs.getString("code"), rs.getString("name_en"), rs.getString("name_fr"), rs.getString("condition_tag"),
            rs.getString("visibility"), rs.getString("status"), rs.getInt("current_version_no"), intOrNull(rs, "published_version_no"), rs.getString("published_by"), inst(rs, "published_at"),
            rs.getString("created_by"), inst(rs, "created_at"), rs.getLong("version"));

    @Override public Page<Template> templates(String t, String status, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + T + " from care_plans.template where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status); }
        keyset(sql, args, cursor);
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        return page(jdbc.query(sql.toString(), TM, args.toArray()), limit, x -> cursor(x.createdAt(), x.id()));
    }
    @Override public Optional<Template> template(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + T + " from care_plans.template where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), TM, t, id).stream().findFirst();
    }
    @Override public boolean templateCodeExists(String t, String code) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from care_plans.template where tenant_id = ? and code = ?)", Boolean.class, t, code));
    }
    @Override public void insertTemplate(String t, Template x) {
        jdbc.update("insert into care_plans.template (tenant_id, id, code, name_en, name_fr, condition_tag, visibility, status, current_version_no, created_by, created_at, updated_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, x.id(), x.code(), x.nameEn(), x.nameFr(), x.conditionTag(), x.visibility(), x.status(), x.currentVersionNo(), x.createdBy(), ts(x.createdAt()), ts(x.createdAt()), x.version());
    }
    @Override public boolean updateTemplate(String t, Template x, long ev) {
        return jdbc.update("update care_plans.template set status = ?, current_version_no = ?, published_version_no = ?, published_by = ?, published_at = ?, updated_at = now(), version = ? where tenant_id = ? and id = ? and version = ?",
                x.status(), x.currentVersionNo(), x.publishedVersionNo(), x.publishedBy(), ts(x.publishedAt()), x.version(), t, x.id(), ev) == 1;
    }
    private static final String V = "template_id, version_no, definition::text as definition, checks::text as checks, verification_status, verified_by, verified_at, verification_note, created_by, created_at";
    private static final RowMapper<TemplateVersion> VM = (rs, i) -> new TemplateVersion(rs.getString("template_id"), rs.getInt("version_no"), definition(rs.getString("definition")), checks(rs.getString("checks")),
            rs.getString("verification_status"), rs.getString("verified_by"), inst(rs, "verified_at"), rs.getString("verification_note"), rs.getString("created_by"), inst(rs, "created_at"));
    @Override public List<TemplateVersion> versions(String t, String templateId) {
        return jdbc.query("select " + V + " from care_plans.template_version where tenant_id = ? and template_id = ? order by version_no desc", VM, t, templateId);
    }
    @Override public Optional<TemplateVersion> version(String t, String templateId, int no) {
        return jdbc.query("select " + V + " from care_plans.template_version where tenant_id = ? and template_id = ? and version_no = ?", VM, t, templateId, no).stream().findFirst();
    }
    @Override public void insertVersion(String t, TemplateVersion v) {
        jdbc.update("insert into care_plans.template_version (tenant_id, template_id, version_no, definition, checks, verification_status, created_by, created_at) values (?,?,?,?::jsonb,?::jsonb,'unverified',?,?)",
                t, v.templateId(), v.versionNo(), definitionJson(v.definition()), checksJson(v.checks()), v.createdBy(), ts(v.createdAt()));
    }
    @Override public boolean verifyVersion(String t, String templateId, int no, String by, Instant at, String note) {
        return jdbc.update("update care_plans.template_version set verification_status = 'verified', verified_by = ?, verified_at = ?, verification_note = ? where tenant_id = ? and template_id = ? and version_no = ? and verification_status = 'unverified'",
                by, ts(at), note, t, templateId, no) == 1;
    }

    // ------------------------------------------------------------------------------------------------ offerings, settings
    private static final String O = "id, template_id, facility_id, price_xaf, billing_period, visit_type_code, slot_minutes, missed_grace_days, escalation_steps::text as escalation_steps, capacity, status, created_at, version";
    private static final RowMapper<Offering> OM = (rs, i) -> new Offering(rs.getString("id"), rs.getString("template_id"), rs.getString("facility_id"), longOrNull(rs, "price_xaf"), rs.getString("billing_period"),
            rs.getString("visit_type_code"), intOrNull(rs, "slot_minutes"), intOrNull(rs, "missed_grace_days"), steps(rs.getString("escalation_steps")), intOrNull(rs, "capacity"), rs.getString("status"),
            inst(rs, "created_at"), rs.getLong("version"));
    @Override public Optional<Offering> offering(String t, String id) {
        return jdbc.query("select " + O + " from care_plans.offering where tenant_id = ? and id = ?", OM, t, id).stream().findFirst();
    }
    @Override public Optional<Offering> offeringFor(String t, String templateId, String facilityId) {
        return jdbc.query("select " + O + " from care_plans.offering where tenant_id = ? and template_id = ? and facility_id = ?", OM, t, templateId, facilityId).stream().findFirst();
    }
    @Override public List<Offering> offerings(String t, Set<String> scope, String templateId) {
        StringBuilder sql = new StringBuilder("select " + O + " from care_plans.offering where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (templateId != null) { sql.append(" and template_id = ?"); args.add(templateId); }
        scope(sql, args, scope, "facility_id");
        sql.append(" order by created_at desc, id desc limit 500");
        return jdbc.query(sql.toString(), OM, args.toArray());
    }
    @Override public void insertOffering(String t, Offering o, String by) {
        jdbc.update("insert into care_plans.offering (tenant_id, id, template_id, facility_id, price_xaf, billing_period, visit_type_code, slot_minutes, missed_grace_days, escalation_steps, capacity, status, created_by, created_at, version) "
                + "values (?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?,?,?)", t, o.id(), o.templateId(), o.facilityId(), o.priceXaf(), o.billingPeriod(), o.visitTypeCode(), o.slotMinutes(), o.missedGraceDays(),
                stepsJson(o.escalationSteps()), o.capacity(), o.status(), by, ts(o.createdAt()), o.version());
    }
    @Override public boolean updateOffering(String t, Offering o, long ev) {
        return jdbc.update("update care_plans.offering set price_xaf = ?, billing_period = ?, visit_type_code = ?, slot_minutes = ?, missed_grace_days = ?, escalation_steps = ?::jsonb, capacity = ?, status = ?, updated_at = now(), version = ? "
                + "where tenant_id = ? and id = ? and version = ?", o.priceXaf(), o.billingPeriod(), o.visitTypeCode(), o.slotMinutes(), o.missedGraceDays(), stepsJson(o.escalationSteps()), o.capacity(), o.status(),
                o.version(), t, o.id(), ev) == 1;
    }
    @Override public int openEnrolmentCount(String t, String offeringId) {
        Integer n = jdbc.queryForObject("select count(*) from care_plans.enrolment where tenant_id = ? and offering_id = ? and status in ('pending_acceptance','pending_payment','active','paused')", Integer.class, t, offeringId);
        return n == null ? 0 : n;
    }
    @Override public Optional<String> setting(String t, String facilityId, String key) {
        return jdbc.query("select value from care_plans.setting where tenant_id = ? and facility_id = ? and key = ? and value is not null", (rs, i) -> rs.getString(1), t, facilityId, key).stream().findFirst();
    }
    @Override public Map<String, String> settings(String t, String facilityId) {
        Map<String, String> m = new LinkedHashMap<>();
        jdbc.query("select key, value from care_plans.setting where tenant_id = ? and facility_id = ? and value is not null", rs -> { m.put(rs.getString(1), rs.getString(2)); }, t, facilityId);
        return m;
    }
    @Override public long putSetting(String t, String facilityId, String key, String value, String by, Long ev) {
        Long cur = jdbc.query("select version from care_plans.setting where tenant_id = ? and facility_id = ? and key = ? for update", (rs, i) -> rs.getLong(1), t, facilityId, key).stream().findFirst().orElse(null);
        long expected = ev == null ? 0 : ev;
        if (cur == null) {
            if (expected != 0) return -1;
            jdbc.update("insert into care_plans.setting (tenant_id, facility_id, key, value, updated_by, version) values (?,?,?,?,?,1)", t, facilityId, key, value, by);
            return 1;
        }
        if (cur != expected) return -1;
        jdbc.update("update care_plans.setting set value = ?, updated_by = ?, updated_at = now(), version = version + 1 where tenant_id = ? and facility_id = ? and key = ?", value, by, t, facilityId, key);
        return cur + 1;
    }

    // ------------------------------------------------------------------------------------------------ enrolments
    private static final String E = "id, facility_id, patient_id, template_id, template_version_no, offering_id, origin, status, primary_clinician_id, care_team, day_rule::text as day_rule, start_date, end_date, "
            + "registry_kind, registry_ref, next_visit_at, last_visit_at, missed_count, seq_base, accepted_by, accepted_at, status_reason, created_by, created_at, version";
    private static List<String> arr(ResultSet rs, String c) throws SQLException {
        Array a = rs.getArray(c);
        return a == null ? List.of() : List.of((String[]) a.getArray());
    }
    private static final RowMapper<Enrolment> EM = (rs, i) -> new Enrolment(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("template_id"), rs.getInt("template_version_no"),
            rs.getString("offering_id"), rs.getString("origin"), rs.getString("status"), rs.getString("primary_clinician_id"), arr(rs, "care_team"), rule(rs.getString("day_rule")), date(rs, "start_date"),
            date(rs, "end_date"), rs.getString("registry_kind"), rs.getString("registry_ref"), inst(rs, "next_visit_at"), inst(rs, "last_visit_at"), rs.getInt("missed_count"), rs.getInt("seq_base"),
            rs.getString("accepted_by"), inst(rs, "accepted_at"), rs.getString("status_reason"), rs.getString("created_by"), inst(rs, "created_at"), rs.getLong("version"));

    @Override public Optional<Enrolment> enrolment(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + E + " from care_plans.enrolment where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), EM, t, id).stream().findFirst();
    }
    @Override public Page<Enrolment> enrolments(String t, Set<String> scope, String status, String member, String patientId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + E + " from care_plans.enrolment where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status); }
        if (member != null) { sql.append(" and (primary_clinician_id = ? or ? = any (care_team))"); args.add(member); args.add(member); }
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        scope(sql, args, scope, "facility_id");
        keyset(sql, args, cursor);
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        return page(jdbc.query(sql.toString(), EM, args.toArray()), limit, x -> cursor(x.createdAt(), x.id()));
    }
    @Override public List<Enrolment> enrolmentsOfPatient(String t, String patientId) {
        return jdbc.query("select " + E + " from care_plans.enrolment where tenant_id = ? and patient_id = ? order by created_at desc limit 100", EM, t, patientId);
    }
    @Override public List<Enrolment> enrolmentsByStatus(String t, Set<String> statuses, int limit) {
        List<Object> args = new ArrayList<>(List.of(t));
        args.addAll(statuses);
        args.add(limit);
        return jdbc.query("select " + E + " from care_plans.enrolment where tenant_id = ? and status in (" + String.join(",", Collections.nCopies(statuses.size(), "?")) + ") order by updated_at limit ?", EM, args.toArray());
    }
    @Override public void insertEnrolment(String t, Enrolment e) {
        jdbc.update(c -> {
            var ps = c.prepareStatement("insert into care_plans.enrolment (tenant_id, id, facility_id, patient_id, template_id, template_version_no, offering_id, origin, status, primary_clinician_id, care_team, day_rule, "
                    + "start_date, end_date, registry_kind, registry_ref, missed_count, seq_base, accepted_by, accepted_at, status_reason, created_by, created_at, updated_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?,?,?,?,?,?,?,?)");
            int k = 1;
            ps.setString(k++, t); ps.setString(k++, e.id()); ps.setString(k++, e.facilityId()); ps.setString(k++, e.patientId()); ps.setString(k++, e.templateId()); ps.setInt(k++, e.templateVersionNo());
            ps.setString(k++, e.offeringId()); ps.setString(k++, e.origin()); ps.setString(k++, e.status()); ps.setString(k++, e.primaryClinicianId()); ps.setArray(k++, c.createArrayOf("text", e.careTeam().toArray()));
            ps.setString(k++, ruleJson(e.dayRule())); ps.setDate(k++, sql(e.startDate())); ps.setDate(k++, sql(e.endDate())); ps.setString(k++, e.registryKind()); ps.setString(k++, e.registryRef());
            ps.setInt(k++, e.missedCount()); ps.setInt(k++, e.seqBase()); ps.setString(k++, e.acceptedBy()); ps.setTimestamp(k++, ts(e.acceptedAt())); ps.setString(k++, e.statusReason()); ps.setString(k++, e.createdBy());
            ps.setTimestamp(k++, ts(e.createdAt())); ps.setTimestamp(k++, ts(e.createdAt())); ps.setLong(k, e.version());
            return ps;
        });
    }
    @Override public boolean updateEnrolment(String t, Enrolment e, long ev) {
        return jdbc.update(c -> {
            var ps = c.prepareStatement("update care_plans.enrolment set status = ?, primary_clinician_id = ?, care_team = ?, day_rule = ?::jsonb, start_date = ?, end_date = ?, next_visit_at = ?, last_visit_at = ?, "
                    + "missed_count = ?, seq_base = ?, accepted_by = ?, accepted_at = ?, status_reason = ?, updated_at = now(), version = ? where tenant_id = ? and id = ? and version = ?");
            int k = 1;
            ps.setString(k++, e.status()); ps.setString(k++, e.primaryClinicianId()); ps.setArray(k++, c.createArrayOf("text", e.careTeam().toArray())); ps.setString(k++, ruleJson(e.dayRule()));
            ps.setDate(k++, sql(e.startDate())); ps.setDate(k++, sql(e.endDate())); ps.setTimestamp(k++, ts(e.nextVisitAt())); ps.setTimestamp(k++, ts(e.lastVisitAt())); ps.setInt(k++, e.missedCount());
            ps.setInt(k++, e.seqBase()); ps.setString(k++, e.acceptedBy()); ps.setTimestamp(k++, ts(e.acceptedAt())); ps.setString(k++, e.statusReason()); ps.setLong(k++, e.version());
            ps.setString(k++, t); ps.setString(k++, e.id()); ps.setLong(k, ev);
            return ps;
        }) == 1;
    }

    // ------------------------------------------------------------------------------------------------ visits
    private static final String VI = "id, enrolment_id, facility_id, seq, planned_at, appointment_id, status, booking_error, cancel_pending, missed_at, escalation_step, follow_up_id, version";
    private static final RowMapper<Visit> VIM = (rs, i) -> new Visit(rs.getString("id"), rs.getString("enrolment_id"), rs.getString("facility_id"), rs.getInt("seq"), inst(rs, "planned_at"),
            rs.getString("appointment_id"), rs.getString("status"), rs.getString("booking_error"), rs.getBoolean("cancel_pending"), inst(rs, "missed_at"), rs.getInt("escalation_step"), rs.getString("follow_up_id"), rs.getLong("version"));
    @Override public List<Visit> visits(String t, String enrolmentId) {
        return jdbc.query("select " + VI + " from care_plans.enrolment_visit where tenant_id = ? and enrolment_id = ? order by seq", VIM, t, enrolmentId);
    }
    @Override public Optional<Visit> visit(String t, String id) {
        return jdbc.query("select " + VI + " from care_plans.enrolment_visit where tenant_id = ? and id = ?", VIM, t, id).stream().findFirst();
    }
    @Override public boolean insertVisitIfAbsent(String t, Visit v) {
        return jdbc.update("insert into care_plans.enrolment_visit (tenant_id, id, enrolment_id, facility_id, seq, planned_at, status, version) values (?,?,?,?,?,?,?,1) on conflict do nothing",
                t, v.id(), v.enrolmentId(), v.facilityId(), v.seq(), ts(v.plannedAt()), v.status()) == 1;
    }
    @Override public boolean updateVisit(String t, Visit v, long ev) {
        return jdbc.update("update care_plans.enrolment_visit set appointment_id = ?, status = ?, booking_error = ?, cancel_pending = ?, missed_at = ?, escalation_step = ?, follow_up_id = ?, updated_at = now(), version = ? "
                + "where tenant_id = ? and id = ? and version = ?", v.appointmentId(), v.status(), v.bookingError(), v.cancelPending(), ts(v.missedAt()), v.escalationStep(), v.followUpId(), v.version(), t, v.id(), ev) == 1;
    }
    @Override public List<Visit> visitsToCancel(String t, int limit) {
        return jdbc.query("select " + VI + " from care_plans.enrolment_visit where tenant_id = ? and cancel_pending order by planned_at limit ?", VIM, t, limit);
    }
    @Override public List<Visit> visitsInStatus(String t, Set<String> statuses, Instant before, int limit) {
        List<Object> args = new ArrayList<>(List.of(t));
        args.addAll(statuses);
        args.add(ts(before));
        args.add(limit);
        return jdbc.query("select " + VI + " from care_plans.enrolment_visit where tenant_id = ? and status in (" + String.join(",", Collections.nCopies(statuses.size(), "?")) + ") and planned_at < ? order by planned_at limit ?", VIM, args.toArray());
    }
    @Override public List<Visit> dueVisits(String t, Set<String> scope, String member, Instant from, Instant to, Set<String> statuses, int limit) {
        StringBuilder sql = new StringBuilder("select v.id, v.enrolment_id, v.facility_id, v.seq, v.planned_at, v.appointment_id, v.status, v.booking_error, v.cancel_pending, v.missed_at, v.escalation_step, v.follow_up_id, v.version "
                + "from care_plans.enrolment_visit v join care_plans.enrolment e on e.tenant_id = v.tenant_id and e.id = v.enrolment_id where v.tenant_id = ? and v.planned_at >= ? and v.planned_at < ? and e.status in ('active','paused')");
        List<Object> args = new ArrayList<>(List.of(t, ts(from), ts(to)));
        sql.append(" and v.status in (").append(String.join(",", Collections.nCopies(statuses.size(), "?"))).append(")");
        args.addAll(statuses);
        if (member != null) { sql.append(" and (e.primary_clinician_id = ? or ? = any (e.care_team))"); args.add(member); args.add(member); }
        scope(sql, args, scope, "v.facility_id");
        sql.append(" order by v.planned_at limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), VIM, args.toArray());
    }

    // ------------------------------------------------------------------------------------------------ checks, refills, reviews
    @Override public void insertCheck(String t, CheckResult c) {
        jdbc.update("insert into care_plans.check_result (tenant_id, id, enrolment_id, visit_id, check_code, value_num, value_text, source, source_ref, recorded_by, recorded_at) values (?,?,?,?,?,?,?,?,?,?,?)",
                t, c.id(), c.enrolmentId(), c.visitId(), c.checkCode(), c.valueNum(), c.valueText(), c.source(), c.sourceRef(), c.recordedBy(), ts(c.recordedAt()));
    }
    @Override public List<CheckResult> checks(String t, String enrolmentId) {
        return jdbc.query("select id, enrolment_id, visit_id, check_code, value_num, value_text, source, source_ref, recorded_by, recorded_at from care_plans.check_result where tenant_id = ? and enrolment_id = ? order by recorded_at, id limit 2000",
                (rs, i) -> new CheckResult(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), inst(rs, "recorded_at")), t, enrolmentId);
    }
    private static final String R = "id, enrolment_id, due_date, status, collected_at, dispense_ref, recorded_by, version";
    private static final RowMapper<Refill> RM = (rs, i) -> new Refill(rs.getString("id"), rs.getString("enrolment_id"), date(rs, "due_date"), rs.getString("status"), inst(rs, "collected_at"), rs.getString("dispense_ref"),
            rs.getString("recorded_by"), rs.getLong("version"));
    @Override public List<Refill> refills(String t, String enrolmentId) {
        return jdbc.query("select " + R + " from care_plans.refill_event where tenant_id = ? and enrolment_id = ? order by due_date desc limit 200", RM, t, enrolmentId);
    }
    @Override public Optional<Refill> refill(String t, String id) {
        return jdbc.query("select " + R + " from care_plans.refill_event where tenant_id = ? and id = ?", RM, t, id).stream().findFirst();
    }
    @Override public boolean insertRefillIfAbsent(String t, Refill r) {
        return jdbc.update("insert into care_plans.refill_event (tenant_id, id, enrolment_id, due_date, status, version) values (?,?,?,?,?,1) on conflict do nothing", t, r.id(), r.enrolmentId(), sql(r.dueDate()), r.status()) == 1;
    }
    @Override public boolean updateRefill(String t, Refill r, long ev) {
        return jdbc.update("update care_plans.refill_event set status = ?, collected_at = ?, dispense_ref = ?, recorded_by = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                r.status(), ts(r.collectedAt()), r.dispenseRef(), r.recordedBy(), r.version(), t, r.id(), ev) == 1;
    }
    @Override public List<Refill> refillsDueBefore(String t, LocalDate before, int limit) {
        return jdbc.query("select " + R + " from care_plans.refill_event where tenant_id = ? and status = 'due' and due_date < ? order by due_date limit ?", RM, t, sql(before), limit);
    }
    private static final String RV = "id, enrolment_id, facility_id, period, status, summary, decisions, follow_up_id, signed_by, signed_at, created_at, version";
    private static final RowMapper<Review> RVM = (rs, i) -> new Review(rs.getString("id"), rs.getString("enrolment_id"), rs.getString("facility_id"), rs.getString("period"), rs.getString("status"), rs.getString("summary"),
            rs.getString("decisions"), rs.getString("follow_up_id"), rs.getString("signed_by"), inst(rs, "signed_at"), inst(rs, "created_at"), rs.getLong("version"));
    @Override public Optional<Review> review(String t, String id) {
        return jdbc.query("select " + RV + " from care_plans.review where tenant_id = ? and id = ?", RVM, t, id).stream().findFirst();
    }
    @Override public List<Review> reviewsOf(String t, String enrolmentId) {
        return jdbc.query("select " + RV + " from care_plans.review where tenant_id = ? and enrolment_id = ? order by period desc limit 120", RVM, t, enrolmentId);
    }
    @Override public boolean insertReviewIfAbsent(String t, Review r) {
        return jdbc.update("insert into care_plans.review (tenant_id, id, enrolment_id, facility_id, period, status, created_at, version) values (?,?,?,?,?,'due',?,1) on conflict do nothing",
                t, r.id(), r.enrolmentId(), r.facilityId(), r.period(), ts(r.createdAt())) == 1;
    }
    @Override public boolean updateReview(String t, Review r, long ev) {
        return jdbc.update("update care_plans.review set status = ?, summary = ?, decisions = ?, follow_up_id = ?, signed_by = ?, signed_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                r.status(), r.summary(), r.decisions(), r.followUpId(), r.signedBy(), ts(r.signedAt()), r.version(), t, r.id(), ev) == 1;
    }
    @Override public List<Review> dueReviews(String t, Set<String> scope, String member, int limit) {
        StringBuilder sql = new StringBuilder("select r.id, r.enrolment_id, r.facility_id, r.period, r.status, r.summary, r.decisions, r.follow_up_id, r.signed_by, r.signed_at, r.created_at, r.version "
                + "from care_plans.review r join care_plans.enrolment e on e.tenant_id = r.tenant_id and e.id = r.enrolment_id where r.tenant_id = ? and r.status = 'due'");
        List<Object> args = new ArrayList<>(List.of(t));
        if (member != null) { sql.append(" and (e.primary_clinician_id = ? or ? = any (e.care_team))"); args.add(member); args.add(member); }
        scope(sql, args, scope, "r.facility_id");
        sql.append(" order by r.created_at desc, r.id desc limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), RVM, args.toArray());
    }

    // ------------------------------------------------------------------------------------------------ subscriptions
    private static final String S = "id, enrolment_id, offering_id, facility_id, patient_id, status, amount_xaf, billing_period, period_start, period_end, invoice_id, paid_invoice_id, collection_id, reminded_at, created_at, version";
    private static final RowMapper<Subscription> SM = (rs, i) -> new Subscription(rs.getString("id"), rs.getString("enrolment_id"), rs.getString("offering_id"), rs.getString("facility_id"), rs.getString("patient_id"),
            rs.getString("status"), longOrNull(rs, "amount_xaf"), rs.getString("billing_period"), date(rs, "period_start"), date(rs, "period_end"), rs.getString("invoice_id"), rs.getString("paid_invoice_id"),
            rs.getString("collection_id"), inst(rs, "reminded_at"), inst(rs, "created_at"), rs.getLong("version"));
    @Override public Optional<Subscription> subscription(String t, String id) {
        return jdbc.query("select " + S + " from care_plans.subscription where tenant_id = ? and id = ?", SM, t, id).stream().findFirst();
    }
    @Override public Optional<Subscription> openSubscriptionOf(String t, String enrolmentId) {
        return jdbc.query("select " + S + " from care_plans.subscription where tenant_id = ? and enrolment_id = ? and status <> 'cancelled'", SM, t, enrolmentId).stream().findFirst();
    }
    @Override public List<Subscription> subscriptionsOfPatient(String t, String patientId) {
        return jdbc.query("select " + S + " from care_plans.subscription where tenant_id = ? and patient_id = ? order by created_at desc limit 100", SM, t, patientId);
    }
    @Override public Page<Subscription> subscriptions(String t, Set<String> scope, String status, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + S + " from care_plans.subscription where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status); }
        scope(sql, args, scope, "facility_id");
        keyset(sql, args, cursor);
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        return page(jdbc.query(sql.toString(), SM, args.toArray()), limit, x -> cursor(x.createdAt(), x.id()));
    }
    @Override public List<Subscription> subscriptionsInStatus(String t, Set<String> statuses, int limit) {
        List<Object> args = new ArrayList<>(List.of(t));
        args.addAll(statuses);
        args.add(limit);
        return jdbc.query("select " + S + " from care_plans.subscription where tenant_id = ? and status in (" + String.join(",", Collections.nCopies(statuses.size(), "?")) + ") order by updated_at limit ?", SM, args.toArray());
    }
    @Override public void insertSubscription(String t, Subscription s) {
        jdbc.update("insert into care_plans.subscription (tenant_id, id, enrolment_id, offering_id, facility_id, patient_id, status, amount_xaf, billing_period, created_at, version) values (?,?,?,?,?,?,?,?,?,?,1)",
                t, s.id(), s.enrolmentId(), s.offeringId(), s.facilityId(), s.patientId(), s.status(), s.amountXaf(), s.billingPeriod(), ts(s.createdAt()));
    }
    @Override public boolean updateSubscription(String t, Subscription s, long ev) {
        return jdbc.update("update care_plans.subscription set status = ?, period_start = ?, period_end = ?, invoice_id = ?, paid_invoice_id = ?, collection_id = ?, reminded_at = ?, "
                + "cancelled_at = case when ? = 'cancelled' then now() else cancelled_at end, updated_at = now(), version = ? where tenant_id = ? and id = ? and version = ?",
                s.status(), sql(s.periodStart()), sql(s.periodEnd()), s.invoiceId(), s.paidInvoiceId(), s.collectionId(), ts(s.remindedAt()), s.status(), s.version(), t, s.id(), ev) == 1;
    }

    // ------------------------------------------------------------------------------------------------ chat
    @Override public Optional<ChatLink> chatLink(String t, String enrolmentId) {
        return jdbc.query("select enrolment_id, opened_by, opened_at, closed_at from care_plans.chat_link where tenant_id = ? and enrolment_id = ?",
                (rs, i) -> new ChatLink(rs.getString(1), rs.getString(2), inst(rs, "opened_at"), inst(rs, "closed_at")), t, enrolmentId).stream().findFirst();
    }
    @Override public void openChat(String t, String enrolmentId, String by, Instant at) {
        jdbc.update("insert into care_plans.chat_link (tenant_id, enrolment_id, opened_by, opened_at) values (?,?,?,?) on conflict (tenant_id, enrolment_id) do update set opened_by = excluded.opened_by, opened_at = excluded.opened_at, closed_at = null",
                t, enrolmentId, by, ts(at));
    }
    @Override public void closeChat(String t, String enrolmentId, Instant at) {
        jdbc.update("update care_plans.chat_link set closed_at = ? where tenant_id = ? and enrolment_id = ? and closed_at is null", ts(at), t, enrolmentId);
    }
    @Override public void insertDisclosure(String t, Disclosure d) {
        jdbc.update("insert into care_plans.chat_disclosure (tenant_id, id, facility_id, conversation_id, message_id, discloser_actor, discloser_role, recipient_actor, recipient_role, patient_id, item_type, item_id, purpose_code, purpose_text, shared_at, delivered_at) "
                + "values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) on conflict do nothing", t, d.id(), d.facilityId(), d.conversationId(), d.messageId(), d.discloserActor(), d.discloserRole(), d.recipientActor(), d.recipientRole(),
                d.patientId(), d.itemType(), d.itemId(), d.purposeCode(), d.purposeText(), ts(d.sharedAt()), ts(d.sharedAt()));
    }
    @Override public List<Disclosure> disclosures(String t, String enrolmentId) {
        return jdbc.query("select id, facility_id, conversation_id, message_id, discloser_actor, discloser_role, recipient_actor, recipient_role, patient_id, item_type, item_id, purpose_code, purpose_text, shared_at, first_viewed_at "
                + "from care_plans.chat_disclosure where tenant_id = ? and conversation_id = ? order by shared_at desc limit 500",
                (rs, i) -> new Disclosure((java.util.UUID) rs.getObject("id"), rs.getString("facility_id"), rs.getString("conversation_id"), rs.getString("message_id"), rs.getString("discloser_actor"), rs.getString("discloser_role"),
                        rs.getString("recipient_actor"), rs.getString("recipient_role"), rs.getString("patient_id"), rs.getString("item_type"), rs.getString("item_id"), rs.getString("purpose_code"), rs.getString("purpose_text"),
                        inst(rs, "shared_at"), inst(rs, "first_viewed_at")), t, enrolmentId);
    }
    @Override public int markDisclosuresViewed(String t, String enrolmentId, String recipient, Instant at) {
        return jdbc.update("update care_plans.chat_disclosure set first_viewed_at = ? where tenant_id = ? and conversation_id = ? and recipient_actor = ? and first_viewed_at is null", ts(at), t, enrolmentId, recipient);
    }
}
