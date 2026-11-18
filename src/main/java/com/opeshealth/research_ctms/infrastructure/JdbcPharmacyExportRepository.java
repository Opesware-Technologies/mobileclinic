package com.opeshealth.research_ctms.infrastructure;

import com.opeshealth.research_ctms.application.PharmacyExportRepository;
import com.opeshealth.research_ctms.domain.PharmacyExports.Source;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.databind.json.JsonMapper;

public class JdbcPharmacyExportRepository implements PharmacyExportRepository {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String COLS = "id, category, protocol_id, salt_key_version, intended_use, k_threshold, requested_facility_ids::text AS rf, included_facility_ids::text AS inc, excluded_facility_ids::text AS exc, requested_by_actor, requested_at, "
            + "status, error_code, error_message, record_count, source_record_count, removed_by_k_anonymity, checksum_sha256, byte_size, zero_phi_attested, certificate_id, scrubbing_log_id";
    private final JdbcTemplate jdbc;

    private static List<String> list(String json) {
        List<String> l = new ArrayList<>();
        JSON.readTree(json).forEach(n -> l.add(n.asString()));
        return l;
    }

    private static final RowMapper<JobRow> MAP = (rs, i) -> new JobRow(rs.getString("id"), rs.getString("category"), rs.getString("protocol_id"), rs.getInt("salt_key_version"), rs.getString("intended_use"), rs.getInt("k_threshold"),
            list(rs.getString("rf")), list(rs.getString("inc")), list(rs.getString("exc")), rs.getString("requested_by_actor"), rs.getTimestamp("requested_at").toInstant(), rs.getString("status"), rs.getString("error_code"),
            rs.getString("error_message"), rs.getLong("record_count"), rs.getLong("source_record_count"), rs.getLong("removed_by_k_anonymity"), rs.getString("checksum_sha256"), rs.getObject("byte_size") == null ? null : rs.getLong("byte_size"),
            rs.getBoolean("zero_phi_attested"), rs.getString("certificate_id"), rs.getString("scrubbing_log_id"));

    public JdbcPharmacyExportRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static String in(int n) { return String.join(",", java.util.Collections.nCopies(n, "?")); }

    @Override public Optional<Salt> studySalt(String tenantId, String protocolId) {
        return jdbc.query("SELECT protocol_id, salt, key_version FROM research_ctms.study_protocol_salts WHERE tenant_id = ? AND protocol_id = ?", (rs, i) -> new Salt(rs.getString(1), rs.getString(2), rs.getInt(3)), tenantId, protocolId).stream().findFirst();
    }

    @Override public List<Source> dispensations(String tenantId, Set<String> facilityIds, int maxRows) {
        if (facilityIds.isEmpty()) return List.of();
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.addAll(facilityIds);
        args.add(maxRows);
        return jdbc.query("SELECT id, facility_id, region, patient_ref, date_of_birth, gender, medication_name, generic_name, atc_code, drug_category, dosage_text, quantity, unit, days_supply, indication_icd10, indication_description, ingested_at "
                + "FROM research_ctms.fhir_dispensation WHERE tenant_id = ? AND facility_id IN (" + in(facilityIds.size()) + ") ORDER BY ingested_at, id LIMIT ?",
                (rs, i) -> new Source(rs.getString("id"), rs.getString("facility_id"), rs.getString("region") == null ? "UNKNOWN" : rs.getString("region"), rs.getString("patient_ref"), rs.getString("date_of_birth"), rs.getString("gender"),
                        rs.getString("medication_name"), rs.getString("generic_name"), rs.getString("atc_code"), rs.getString("drug_category"), rs.getString("dosage_text"), rs.getDouble("quantity"), rs.getString("unit"),
                        rs.getObject("days_supply") == null ? null : rs.getInt("days_supply"), rs.getString("indication_icd10"), rs.getString("indication_description"), rs.getTimestamp("ingested_at").toInstant()), args.toArray());
    }

    @Override public long countDispensations(String tenantId, Set<String> facilityIds) {
        if (facilityIds.isEmpty()) return 0;
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        args.addAll(facilityIds);
        Long n = jdbc.queryForObject("SELECT count(*) FROM research_ctms.fhir_dispensation WHERE tenant_id = ? AND facility_id IN (" + in(facilityIds.size()) + ")", Long.class, args.toArray());
        return n == null ? 0 : n;
    }

    @Override public void insertJob(String tenantId, JobRow j, String payload) {
        jdbc.update("INSERT INTO research_ctms.pharmacy_export_job (tenant_id, id, category, protocol_id, salt_key_version, intended_use, k_threshold, requested_facility_ids, included_facility_ids, excluded_facility_ids, requested_by_actor, requested_at, status, error_code, "
                + "error_message, record_count, source_record_count, removed_by_k_anonymity, checksum_sha256, byte_size, payload, zero_phi_attested, certificate_id, scrubbing_log_id) VALUES (?,?,?,?,?,?,?,?::jsonb,?::jsonb,?::jsonb,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                tenantId, j.id(), j.category(), j.protocolId(), j.saltKeyVersion(), j.intendedUse(), j.kThreshold(), JSON.writeValueAsString(j.requestedFacilityIds()), JSON.writeValueAsString(j.includedFacilityIds()), JSON.writeValueAsString(j.excludedFacilityIds()),
                j.requestedBy(), Timestamp.from(j.requestedAt()), j.status(), j.errorCode(), j.errorMessage(), j.recordCount(), j.sourceRecordCount(), j.removedByK(), j.checksum(), j.byteSize(), payload, j.zeroPhiAttested(), j.certificateId(), j.scrubbingLogId());
    }

    @Override public Optional<JobRow> findJob(String tenantId, String id) {
        return jdbc.query("SELECT " + COLS + " FROM research_ctms.pharmacy_export_job WHERE tenant_id = ? AND id = ?", MAP, tenantId, id).stream().findFirst();
    }

    @Override public List<JobRow> jobs(String tenantId, String afterId, int limit) {
        return jdbc.query("SELECT " + COLS + " FROM research_ctms.pharmacy_export_job WHERE tenant_id = ? AND (?::text IS NULL OR (requested_at, id) < (SELECT requested_at, id FROM research_ctms.pharmacy_export_job WHERE tenant_id = ? AND id = ?)) ORDER BY requested_at DESC, id DESC LIMIT ?",
                MAP, tenantId, afterId, tenantId, afterId, limit);
    }
}
