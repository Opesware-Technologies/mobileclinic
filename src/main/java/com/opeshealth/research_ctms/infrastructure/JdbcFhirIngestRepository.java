package com.opeshealth.research_ctms.infrastructure;

import com.opeshealth.research_ctms.application.FhirIngestRepository;
import com.opeshealth.research_ctms.domain.FhirDispenseIngest.Dispense;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.databind.json.JsonMapper;

public class JdbcFhirIngestRepository implements FhirIngestRepository {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String COLS = "id, facility_id, received_at, source_actor, errors::text AS errors, payload_bytes, status, resolved_at, resolved_by, version";
    private final JdbcTemplate jdbc;

    private final RowMapper<DeadLetter> map = (rs, i) -> {
        List<String> errs = new ArrayList<>();
        JSON.readTree(rs.getString("errors")).forEach(n -> errs.add(n.asString()));
        Timestamp resolved = rs.getTimestamp("resolved_at");
        return new DeadLetter(rs.getString("id"), rs.getString("facility_id"), rs.getTimestamp("received_at").toInstant(), rs.getString("source_actor"), errs, rs.getInt("payload_bytes"), rs.getString("status"),
                resolved == null ? null : resolved.toInstant(), rs.getString("resolved_by"), rs.getLong("version"));
    };

    public JdbcFhirIngestRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override public Set<String> knownExternalKeys(String tenantId, Set<String> keys) {
        if (keys.isEmpty()) return Set.of();
        String in = String.join(",", java.util.Collections.nCopies(keys.size(), "?"));
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.addAll(keys);
        return new HashSet<>(jdbc.queryForList("SELECT external_key FROM research_ctms.fhir_dispensation WHERE tenant_id = ? AND external_key IN (" + in + ")", String.class, args.toArray()));
    }

    @Override public boolean insertDispense(String tenantId, String id, String facilityId, Dispense d, String actor, Instant at) {
        return jdbc.update("INSERT INTO research_ctms.fhir_dispensation (tenant_id, id, facility_id, external_key, patient_ref, date_of_birth, gender, region, medication_name, generic_name, atc_code, drug_category, dosage_text, quantity, unit, days_supply, "
                + "indication_icd10, indication_description, ingested_by, ingested_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING",
                tenantId, id, facilityId, d.externalKey(), d.patientRef(), d.dateOfBirth() == null ? null : d.dateOfBirth().substring(0, Math.min(10, d.dateOfBirth().length())), d.gender(), d.region(), d.medicationName(), d.genericName(), d.atcCode(), d.drugCategory(),
                d.dosageText(), d.quantity(), d.unit(), d.daysSupply(), d.indicationIcd10(), d.indicationDescription(), actor, Timestamp.from(at)) == 1;
    }

    @Override public void insertDeadLetter(String tenantId, String id, String facilityId, Instant at, String actor, List<String> errors, String rawPayloadJson) {
        jdbc.update("INSERT INTO research_ctms.fhir_dead_letter (tenant_id, id, facility_id, received_at, source_actor, errors, payload_bytes, raw_payload) VALUES (?,?,?,?,?,?::jsonb,?,?::jsonb)",
                tenantId, id, facilityId, Timestamp.from(at), actor, JSON.writeValueAsString(errors), rawPayloadJson == null ? 0 : rawPayloadJson.getBytes(java.nio.charset.StandardCharsets.UTF_8).length, rawPayloadJson);
    }

    @Override public List<DeadLetter> deadLetters(String tenantId, String status, String afterId, int limit) {
        return jdbc.query("SELECT " + COLS + " FROM research_ctms.fhir_dead_letter WHERE tenant_id = ? AND (?::text IS NULL OR status = ?) AND (?::text IS NULL OR (received_at, id) < (SELECT received_at, id FROM research_ctms.fhir_dead_letter WHERE tenant_id = ? AND id = ?)) ORDER BY received_at DESC, id DESC LIMIT ?",
                map, tenantId, status, status, afterId, tenantId, afterId, limit);
    }

    @Override public Optional<DeadLetter> findDeadLetter(String tenantId, String id) {
        return jdbc.query("SELECT " + COLS + " FROM research_ctms.fhir_dead_letter WHERE tenant_id = ? AND id = ?", map, tenantId, id).stream().findFirst();
    }

    @Override public Optional<String> pendingPayload(String tenantId, String id) {
        return jdbc.query("SELECT raw_payload::text FROM research_ctms.fhir_dead_letter WHERE tenant_id = ? AND id = ? AND status = 'pending_replay' AND raw_payload IS NOT NULL", (rs, i) -> rs.getString(1), tenantId, id).stream().findFirst();
    }

    @Override public boolean resolveDeadLetter(String tenantId, String id, String status, String actor, Instant at) {
        return jdbc.update("UPDATE research_ctms.fhir_dead_letter SET status = ?, raw_payload = NULL, resolved_at = ?, resolved_by = ?, version = version + 1 WHERE tenant_id = ? AND id = ? AND status = 'pending_replay'",
                status, Timestamp.from(at), actor, tenantId, id) == 1;
    }
}
