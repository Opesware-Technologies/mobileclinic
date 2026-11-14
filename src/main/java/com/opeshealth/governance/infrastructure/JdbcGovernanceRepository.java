package com.opeshealth.governance.infrastructure;

import com.opeshealth.governance.application.GovernanceRepository;
import com.opeshealth.governance.domain.Forms;
import com.opeshealth.governance.domain.Governance.*;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public class JdbcGovernanceRepository implements GovernanceRepository {
    private final JdbcTemplate jdbc;
    private final JsonMapper mapper = JsonMapper.builder().build();

    public JdbcGovernanceRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant inst(Timestamp t) { return t == null ? null : t.toInstant(); }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    private <T> Page<T> page(StringBuilder sql, List<Object> args, String col, String cursor, int limit, RowMapper<T> m, Function<T, String> id, Function<T, Instant> at) {
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (").append(col).append(", id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by ").append(col).append(" desc, id desc limit ?");
        args.add(limit + 1);
        List<T> rows = new ArrayList<>(jdbc.query(sql.toString(), m, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            T last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((at.apply(last) + "|" + id.apply(last)).getBytes());
        }
        return new Page<>(rows, next);
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    // ---- forms -----------------------------------------------------------------------------------------------------------
    private static Forms.Template template(ResultSet rs, int n) throws SQLException {
        return new Forms.Template(rs.getString("id"), rs.getString("form_code"), rs.getInt("current_version"), Forms.Status.fromDb(rs.getString("status")), rs.getString("created_by_actor"), rs.getTimestamp("created_at").toInstant(), rs.getLong("version"));
    }

    @Override public boolean formCodeExists(String t, String code) { return count("select count(*) from governance.form_template where tenant_id = ? and form_code = ?", t, code) > 0; }

    @Override
    public void insertForm(String t, Forms.Template x) {
        jdbc.update("insert into governance.form_template (tenant_id, id, form_code, current_version, status, created_by_actor, created_at, version) values (?,?,?,?,?,?,?,?)", t, x.id(), x.formCode(), x.currentVersion(), x.status().db(), x.createdByActor(), ts(x.createdAt()), x.version());
    }

    @Override
    public Optional<Forms.Template> findForm(String t, String id, boolean forUpdate) {
        return jdbc.query("select id, form_code, current_version, status, created_by_actor, created_at, version from governance.form_template where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcGovernanceRepository::template, t, id).stream().findFirst();
    }

    @Override
    public boolean saveFormHead(String t, Forms.Template before, int newCurrentVersion, Forms.Status status) {
        return jdbc.update("update governance.form_template set current_version = ?, status = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?", newCurrentVersion, status.db(), t, before.id(), before.version()) > 0;
    }

    @Override
    public void insertFormVersion(String t, String formId, Forms.Version v) {
        List<Map<String, Object>> fields = v.fields().stream().map(f -> {
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("id", f.id()); m.put("key", f.key()); m.put("labelEn", f.labelEn()); m.put("labelFr", f.labelFr()); m.put("type", f.type().db()); m.put("required", f.required());
            m.put("options", f.options()); m.put("terminologyBinding", f.terminologyBinding()); m.put("conditionalOnFieldKey", f.conditionalOnFieldKey()); m.put("conditionalEqualsValue", f.conditionalEqualsValue());
            return m;
        }).toList();
        jdbc.update("insert into governance.form_template_version (tenant_id, form_id, version, version_label, blueprint_section, module_number, title_en, title_fr, fields, changelog_note, updated_by_actor, updated_at) values (?,?,?,?,?,?,?,?,?::jsonb,?,?,?)",
                t, formId, v.version(), v.versionLabel(), v.blueprintSection(), v.moduleNumber(), v.titleEn(), v.titleFr(), mapper.writeValueAsString(fields), v.changelogNote(), v.updatedByActor(), ts(v.updatedAt()));
    }

    private Forms.Version version(ResultSet rs, int n) throws SQLException {
        List<Forms.Field> fields = new ArrayList<>();
        for (JsonNode f : mapper.readTree(rs.getString("fields"))) {
            List<String> opts = new ArrayList<>();
            if (f.has("options") && f.get("options").isArray()) for (JsonNode o : f.get("options")) opts.add(o.asString());
            fields.add(new Forms.Field(text(f, "id"), text(f, "key"), text(f, "labelEn"), text(f, "labelFr"), Forms.FieldType.fromDb(text(f, "type")), f.path("required").asBoolean(false), opts, text(f, "terminologyBinding"),
                    text(f, "conditionalOnFieldKey"), text(f, "conditionalEqualsValue")));
        }
        return new Forms.Version(rs.getInt("version"), rs.getString("version_label"), rs.getString("blueprint_section"), rs.getInt("module_number"), rs.getString("title_en"), rs.getString("title_fr"), fields, rs.getString("changelog_note"),
                rs.getString("updated_by_actor"), rs.getTimestamp("updated_at").toInstant());
    }

    private static String text(JsonNode n, String k) { return n.hasNonNull(k) ? n.get(k).asString() : null; }

    private static final String VER = "version, version_label, blueprint_section, module_number, title_en, title_fr, fields::text as fields, changelog_note, updated_by_actor, updated_at";

    @Override
    public Optional<Forms.Version> findFormVersion(String t, String formId, int v) {
        return jdbc.query("select " + VER + " from governance.form_template_version where tenant_id = ? and form_id = ? and version = ?", this::version, t, formId, v).stream().findFirst();
    }

    @Override
    public List<Forms.Version> formVersions(String t, String formId) {
        return jdbc.query("select " + VER + " from governance.form_template_version where tenant_id = ? and form_id = ? order by version", this::version, t, formId);
    }

    @Override
    public Page<Forms.Template> forms(String t, Forms.Status status, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select id, form_code, current_version, status, created_by_actor, created_at, version from governance.form_template where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        return page(sql, args, "created_at", cursor, limit, JdbcGovernanceRepository::template, Forms.Template::id, Forms.Template::createdAt);
    }

    private Forms.Submission submission(ResultSet rs, int n) throws SQLException {
        Map<String, Object> values = mapper.readValue(rs.getString("values_json"), mapper.getTypeFactory().constructMapType(java.util.LinkedHashMap.class, String.class, Object.class));
        return new Forms.Submission(rs.getString("id"), rs.getString("facility_id"), rs.getString("form_id"), rs.getString("form_code"), rs.getString("form_title"), rs.getInt("locked_version"), rs.getString("locked_version_label"),
                rs.getString("patient_id"), rs.getString("patient_name"), rs.getString("submitted_by_actor"), rs.getTimestamp("submitted_at").toInstant(), values, rs.getString("verification_hash"));
    }

    private static final String SUB = "id, facility_id, form_id, form_code, form_title, locked_version, locked_version_label, patient_id, patient_name, submitted_by_actor, submitted_at, values_json::text as values_json, verification_hash";

    @Override
    public void insertSubmission(String t, Forms.Submission s) {
        jdbc.update("insert into governance.form_submission (tenant_id, id, facility_id, form_id, form_code, form_title, locked_version, locked_version_label, patient_id, patient_name, submitted_by_actor, submitted_at, values_json, verification_hash) values (?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb,?)",
                t, s.id(), s.facilityId(), s.formId(), s.formCode(), s.formTitle(), s.lockedVersion(), s.lockedVersionLabel(), s.patientId(), s.patientName(), s.submittedByActor(), ts(s.submittedAt()), mapper.writeValueAsString(s.values()), s.verificationHash());
    }

    @Override
    public Optional<Forms.Submission> findSubmission(String t, String id) {
        return jdbc.query("select " + SUB + " from governance.form_submission where tenant_id = ? and id = ?", this::submission, t, id).stream().findFirst();
    }

    @Override
    public Page<Forms.Submission> submissions(String t, String formId, String patientId, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + SUB + " from governance.form_submission where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (formId != null) { sql.append(" and form_id = ?"); args.add(formId); }
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        scope(sql, args, facilityScope);
        return page(sql, args, "submitted_at", cursor, limit, this::submission, Forms.Submission::id, Forms.Submission::submittedAt);
    }

    // ---- terminology -----------------------------------------------------------------------------------------------------
    private Concept concept(ResultSet rs, int n) throws SQLException {
        List<Mapping> ms = new ArrayList<>();
        for (JsonNode m : mapper.readTree(rs.getString("mappings"))) ms.add(new Mapping(CodeSystem.fromDb(m.get("system").asString()), m.get("code").asString(), text(m, "display"), Equivalence.fromDb(m.get("equivalence").asString())));
        return new Concept(rs.getString("id"), Domain.fromDb(rs.getString("domain")), rs.getString("primary_code"), CodeSystem.fromDb(rs.getString("primary_system")), rs.getString("display_en"), rs.getString("display_fr"),
                rs.getString("minsante_category"), "active".equals(rs.getString("status")), ms, rs.getString("created_by_actor"), rs.getTimestamp("created_at").toInstant(), rs.getLong("version"));
    }

    private static final String CON = "id, domain, primary_code, primary_system, display_en, display_fr, minsante_category, status, mappings::text as mappings, created_by_actor, created_at, version";

    @Override public boolean conceptExists(String t, CodeSystem s, String code) { return count("select count(*) from governance.terminology_concept where tenant_id = ? and primary_system = ? and primary_code = ?", t, s.db(), code) > 0; }

    @Override
    public void insertConcept(String t, Concept c) {
        List<Map<String, Object>> ms = c.mappings().stream().map(m -> {
            Map<String, Object> x = new java.util.LinkedHashMap<>();
            x.put("system", m.system().db()); x.put("code", m.code()); x.put("display", m.display()); x.put("equivalence", m.equivalence().db());
            return x;
        }).toList();
        jdbc.update("insert into governance.terminology_concept (tenant_id, id, domain, primary_code, primary_system, display_en, display_fr, minsante_category, status, mappings, created_by_actor, created_at, version) values (?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?)",
                t, c.id(), c.domain().db(), c.primaryCode(), c.primarySystem().db(), c.displayEn(), c.displayFr(), c.minsanteCategory(), c.active() ? "active" : "deprecated", mapper.writeValueAsString(ms), c.createdByActor(), ts(c.createdAt()), c.version());
    }

    @Override
    public Optional<Concept> findConcept(String t, String id) {
        return jdbc.query("select " + CON + " from governance.terminology_concept where tenant_id = ? and id = ?", this::concept, t, id).stream().findFirst();
    }

    @Override
    public Page<Concept> concepts(String t, Domain domain, CodeSystem system, String q, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + CON + " from governance.terminology_concept where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (domain != null) { sql.append(" and domain = ?"); args.add(domain.db()); }
        if (system != null) { sql.append(" and primary_system = ?"); args.add(system.db()); }
        if (q != null) {
            String like = "%" + q.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            sql.append(" and (lower(primary_code) like ? or lower(display_en) like ? or lower(display_fr) like ?)");
            args.add(like); args.add(like); args.add(like);
        }
        return page(sql, args, "created_at", cursor, limit, this::concept, Concept::id, Concept::createdAt);
    }

    // ---- rules -----------------------------------------------------------------------------------------------------------
    private static final String RULE = "id, rule_code, name_en, name_fr, module_number, trigger_event, condition_expression, action_type, action_target, is_enabled, last_triggered_at, trigger_count, created_by_actor, created_at, version";

    private static Rule rule(ResultSet rs, int n) throws SQLException {
        return new Rule(rs.getString("id"), rs.getString("rule_code"), rs.getString("name_en"), rs.getString("name_fr"), rs.getInt("module_number"), rs.getString("trigger_event"), rs.getString("condition_expression"),
                rs.getString("action_type"), rs.getString("action_target"), rs.getBoolean("is_enabled"), inst(rs.getTimestamp("last_triggered_at")), rs.getLong("trigger_count"), rs.getString("created_by_actor"),
                rs.getTimestamp("created_at").toInstant(), rs.getLong("version"));
    }

    @Override public boolean ruleCodeExists(String t, String code) { return count("select count(*) from governance.workflow_rule where tenant_id = ? and rule_code = ?", t, code) > 0; }

    @Override
    public void insertRule(String t, Rule r) {
        jdbc.update("insert into governance.workflow_rule (tenant_id, id, rule_code, name_en, name_fr, module_number, trigger_event, condition_expression, action_type, action_target, is_enabled, last_triggered_at, trigger_count, created_by_actor, created_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, r.id(), r.ruleCode(), r.nameEn(), r.nameFr(), r.moduleNumber(), r.triggerEvent(), r.conditionExpression(), r.actionType(), r.actionTarget(), r.enabled(), ts(r.lastTriggeredAt()), r.triggerCount(), r.createdByActor(), ts(r.createdAt()), r.version());
    }

    @Override
    public Optional<Rule> findRule(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + RULE + " from governance.workflow_rule where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcGovernanceRepository::rule, t, id).stream().findFirst();
    }

    @Override
    public boolean saveRule(String t, Rule before, Rule a) {
        return jdbc.update("update governance.workflow_rule set is_enabled = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?", a.enabled(), t, a.id(), before.version()) > 0;
    }

    @Override
    public Page<Rule> rules(String t, Boolean enabled, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + RULE + " from governance.workflow_rule where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (enabled != null) { sql.append(" and is_enabled = ?"); args.add(enabled); }
        return page(sql, args, "created_at", cursor, limit, JdbcGovernanceRepository::rule, Rule::id, Rule::createdAt);
    }

    // ---- change requests -------------------------------------------------------------------------------------------------
    @Override
    public long nextSequence(String t, String name, int year, long start) {
        // reuse the generic per-tenant counter table of the platform kernel is not available; the CR counter is derived atomically from a dedicated row
        jdbc.update("insert into governance.cr_counter (tenant_id, name, year, next_value) values (?,?,?,?) on conflict (tenant_id, name, year) do nothing", t, name, year, start);
        Long used = jdbc.queryForObject("update governance.cr_counter set next_value = next_value + 1 where tenant_id = ? and name = ? and year = ? returning next_value - 1", Long.class, t, name, year);
        return used;
    }

    private static final String CR = "id, cr_number, title, wave_or_phase, modules_affected::text as modules_affected, additive_only_verified, backup_snapshot_id, feature_flag_key, pilot_tenant_id, rollback_plan, status, requested_by_actor, approved_by_actor, deployed_at, created_at, version";

    private ChangeRequest change(ResultSet rs, int n) throws SQLException {
        List<Integer> mods = new ArrayList<>();
        for (JsonNode m : mapper.readTree(rs.getString("modules_affected"))) mods.add(m.asInt());
        return new ChangeRequest(rs.getString("id"), rs.getString("cr_number"), rs.getString("title"), rs.getString("wave_or_phase"), mods, rs.getBoolean("additive_only_verified"), rs.getString("backup_snapshot_id"),
                rs.getString("feature_flag_key"), rs.getString("pilot_tenant_id"), rs.getString("rollback_plan"), CrStatus.fromDb(rs.getString("status")), rs.getString("requested_by_actor"), rs.getString("approved_by_actor"),
                inst(rs.getTimestamp("deployed_at")), rs.getTimestamp("created_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public void insertChange(String t, ChangeRequest c) {
        jdbc.update("insert into governance.change_request (tenant_id, id, cr_number, title, wave_or_phase, modules_affected, additive_only_verified, backup_snapshot_id, feature_flag_key, pilot_tenant_id, rollback_plan, status, requested_by_actor, created_at, version) values (?,?,?,?,?,?::jsonb,?,?,?,?,?,?,?,?,?)",
                t, c.id(), c.crNumber(), c.title(), c.waveOrPhase(), mapper.writeValueAsString(c.modulesAffected()), c.additiveOnlyVerified(), c.backupSnapshotId(), c.featureFlagKey(), c.pilotTenantId(), c.rollbackPlan(), c.status().db(), c.requestedByActor(), ts(c.createdAt()), c.version());
    }

    @Override
    public Optional<ChangeRequest> findChange(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + CR + " from governance.change_request where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), this::change, t, id).stream().findFirst();
    }

    @Override
    public boolean saveChange(String t, ChangeRequest before, ChangeRequest a) {
        return jdbc.update("update governance.change_request set status = ?, approved_by_actor = ?, deployed_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?", a.status().db(), a.approvedByActor(), ts(a.deployedAt()), t, a.id(), before.version()) > 0;
    }

    @Override
    public Page<ChangeRequest> changes(String t, CrStatus status, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + CR + " from governance.change_request where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        return page(sql, args, "created_at", cursor, limit, this::change, ChangeRequest::id, ChangeRequest::createdAt);
    }

    @Override
    public void ensureSequenceAtLeast(String t, String name, int year, long nextValue) {
        jdbc.update("insert into governance.cr_counter (tenant_id, name, year, next_value) values (?,?,?,?) on conflict (tenant_id, name, year) do update set next_value = greatest(governance.cr_counter.next_value, excluded.next_value)", t, name, year, nextValue);
    }

    @Override
    public boolean changeNumberTaken(String t, String crNumber) {
        return count("select count(*) from governance.change_request where tenant_id = ? and cr_number = ?", t, crNumber) > 0;
    }
}
