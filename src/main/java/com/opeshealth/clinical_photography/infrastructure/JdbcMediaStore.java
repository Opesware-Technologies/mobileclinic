package com.opeshealth.clinical_photography.infrastructure;

import com.opeshealth.clinical_photography.application.ClinicalMediaService.Asset;
import com.opeshealth.clinical_photography.application.ClinicalMediaService.Page;
import com.opeshealth.clinical_photography.application.ClinicalMediaService.Store;
import com.opeshealth.platform.application.DocumentStoreException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** Runs inside the caller's tenant transaction (forced RLS); tenant_id is also always in the predicate. */
public class JdbcMediaStore implements Store {
    private final JdbcTemplate jdbc;

    public JdbcMediaStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static final String COLS = "asset_id, facility_id, patient_id, encounter_ref, media_type, content_type, body_site, description, consent_ref, consent_scope, sha256, size_bytes, storage_key, status, retire_reason, "
            + "captured_by, captured_at, version, created_at, updated_at, request_hash";
    private static final RowMapper<Asset> MAP = (rs, i) -> new Asset(rs.getObject("asset_id", UUID.class), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("encounter_ref"), rs.getString("media_type"),
            rs.getString("content_type"), rs.getString("body_site"), rs.getString("description"), rs.getString("consent_ref"), rs.getString("consent_scope"), rs.getString("sha256"), rs.getLong("size_bytes"),
            rs.getString("storage_key"), rs.getString("status"), rs.getString("retire_reason"), rs.getString("captured_by"), rs.getTimestamp("captured_at").toInstant(), rs.getLong("version"),
            rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(), rs.getString("request_hash"));

    @Override public Optional<Asset> findByKey(String tenantId, String idemKey) {
        return jdbc.query("select " + COLS + " from clinical_photography.media_asset where tenant_id = ? and idempotency_key = ?", MAP, tenantId, idemKey).stream().findFirst();
    }
    @Override public void insert(String tenantId, String idemKey, Asset a) {
        jdbc.update("insert into clinical_photography.media_asset (asset_id, tenant_id, facility_id, patient_id, encounter_ref, media_type, content_type, body_site, description, consent_ref, consent_scope, sha256, size_bytes, "
                + "storage_key, status, captured_by, captured_at, idempotency_key, request_hash, created_at, updated_at) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                a.id(), tenantId, a.facilityId(), a.patientId(), a.encounterRef(), a.mediaType(), a.contentType(), a.bodySite(), a.description(), a.consentRef(), a.consentScope(), a.sha256(), a.sizeBytes(),
                a.storageKey(), a.status(), a.capturedBy(), Timestamp.from(a.capturedAt()), idemKey, a.requestHash(), Timestamp.from(a.createdAt()), Timestamp.from(a.updatedAt()));
    }
    @Override public Optional<Asset> find(String tenantId, UUID id) {
        return jdbc.query("select " + COLS + " from clinical_photography.media_asset where tenant_id = ? and asset_id = ?", MAP, tenantId, id).stream().findFirst();
    }
    @Override public Page<Asset> list(String tenantId, String patientId, String status, String cursor, int limit) {
        Object[] c = cursor(cursor);
        List<Asset> rows = new ArrayList<>(jdbc.query("select " + COLS + " from clinical_photography.media_asset where tenant_id = ? and (?::text is null or patient_id = ?) and (?::text is null or status = ?) "
                + "and (?::timestamptz is null or (created_at, asset_id) < (?::timestamptz, ?::uuid)) order by created_at desc, asset_id desc limit ?", MAP, tenantId, patientId, patientId, status, status, c[0], c[0], c[1], limit + 1));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); next = rows.get(limit - 1).createdAt() + "|" + rows.get(limit - 1).id(); }
        return new Page<>(rows, next);
    }
    @Override public boolean update(String tenantId, UUID id, long expectedVersion, String status, String bodySite, String description, String retireReason) {
        return jdbc.update("update clinical_photography.media_asset set status = ?, body_site = ?, description = ?, retire_reason = coalesce(?, retire_reason), version = version + 1, updated_at = now() "
                + "where tenant_id = ? and asset_id = ? and version = ?", status, bodySite, description, retireReason, tenantId, id, expectedVersion) == 1;
    }

    private static Object[] cursor(String cursor) {
        if (cursor == null) return new Object[] {null, null};
        try { int bar = cursor.indexOf('|'); return new Object[] {Timestamp.from(Instant.parse(cursor.substring(0, bar))), UUID.fromString(cursor.substring(bar + 1)).toString()}; }
        catch (RuntimeException e) { throw new DocumentStoreException(DocumentStoreException.Kind.INVALID, "invalid cursor"); }
    }
}
