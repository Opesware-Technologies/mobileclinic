package com.opeshealth.analytics_ai.infrastructure;

import com.opeshealth.analytics_ai.application.AiSuggestionService.Store;
import com.opeshealth.analytics_ai.application.AiSuggestionService.Suggestion;
import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** Runs inside the caller's tenant transaction (forced RLS). The decision is the newest row of the governance log for this suggestion. */
public class JdbcAiSuggestionStore implements Store {
    private final JdbcTemplate jdbc;

    public JdbcAiSuggestionStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static final String SEL = "select s.suggestion_id, s.facility_id, s.purpose, s.model_name, s.adapter, s.input_hash, s.redaction_count, s.suggestion_text, s.requested_by, s.created_at, s.request_hash, "
            + "(select d.decision from analytics_ai.ai_services_decision d where d.tenant_id = s.tenant_id and d.suggestion_ref = s.suggestion_id::text order by d.created_at desc, d.decision_id desc limit 1) as decision "
            + "from analytics_ai.ai_services_suggestion s where s.tenant_id = ? and ";
    private static final RowMapper<Suggestion> MAP = (rs, i) -> new Suggestion(rs.getObject("suggestion_id", UUID.class), rs.getString("facility_id"), rs.getString("purpose"), rs.getString("model_name"),
            rs.getString("adapter"), rs.getString("input_hash"), rs.getInt("redaction_count"), rs.getString("suggestion_text"), rs.getString("requested_by"), rs.getTimestamp("created_at").toInstant(), rs.getString("request_hash"), rs.getString("decision"));

    @Override public Optional<Suggestion> findByKey(String tenantId, String key) { return jdbc.query(SEL + "s.idempotency_key = ?", MAP, tenantId, key).stream().findFirst(); }

    @Override public Optional<Suggestion> find(String tenantId, UUID id) { return jdbc.query(SEL + "s.suggestion_id = ?", MAP, tenantId, id).stream().findFirst(); }

    @Override public void insert(String tenantId, String key, Suggestion s) {
        jdbc.update("insert into analytics_ai.ai_services_suggestion (suggestion_id, tenant_id, facility_id, purpose, model_name, adapter, input_hash, redaction_count, suggestion_text, requested_by, idempotency_key, request_hash, created_at) "
                + "values (?,?,?,?,?,?,?,?,?,?,?,?,?)", s.id(), tenantId, s.facilityId(), s.purpose(), s.modelName(), s.adapter(), s.inputHash(), s.redactionCount(), s.text(), s.requestedBy(), key, s.requestHash(), Timestamp.from(s.createdAt()));
    }
}
