package com.opeshealth.patient_engagement.infrastructure;

import com.opeshealth.patient_engagement.application.messaging.ChatAttachmentRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC adapter for Health Chat attachments; tenant filtered explicitly AND under forced RLS. No DELETE statements exist here. */
public class JdbcChatAttachmentRepository implements ChatAttachmentRepository {
    private static final String META = "id, conversation_id, facility_id, patient_id, uploader_actor, uploader_name, message_id, kind, content_type, file_name, byte_size, sha256, width, height, uploaded_at";
    private final JdbcTemplate jdbc;

    public JdbcChatAttachmentRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant ts(Timestamp t) { return t == null ? null : t.toInstant(); }
    private static Attachment map(ResultSet rs) throws SQLException {
        return new Attachment(rs.getString("id"), rs.getString("conversation_id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("uploader_actor"),
                rs.getString("uploader_name"), rs.getString("message_id"), rs.getString("kind"), rs.getString("content_type"), rs.getString("file_name"), rs.getInt("byte_size"),
                rs.getString("sha256"), (Integer) rs.getObject("width"), (Integer) rs.getObject("height"), ts(rs.getTimestamp("uploaded_at")));
    }

    @Override
    public void insert(String t, Attachment a, byte[] bytes, byte[] thumbnail) {
        jdbc.update("insert into patient_engagement.cm_attachment (tenant_id, " + META + ", bytes, thumbnail) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, a.id(), a.conversationId(), a.facilityId(), a.patientId(), a.uploaderActor(), a.uploaderName(), a.messageId(), a.kind(), a.contentType(), a.fileName(), a.byteSize(),
                a.sha256(), a.width(), a.height(), ts(a.uploadedAt()), bytes, thumbnail);
    }

    @Override
    public Optional<Attachment> find(String t, String id) {
        if (id == null || id.length() > 120) return Optional.empty();
        return jdbc.query("select " + META + " from patient_engagement.cm_attachment where tenant_id = ? and id = ?", (rs, i) -> map(rs), t, id).stream().findFirst();
    }

    @Override
    public Optional<byte[]> bytes(String t, String id) {
        return jdbc.query("select bytes from patient_engagement.cm_attachment where tenant_id = ? and id = ?", (rs, i) -> rs.getBytes(1), t, id).stream().findFirst();
    }

    @Override
    public Optional<byte[]> thumbnail(String t, String id) {
        return jdbc.query("select thumbnail from patient_engagement.cm_attachment where tenant_id = ? and id = ? and thumbnail is not null", (rs, i) -> rs.getBytes(1), t, id).stream().findFirst();
    }

    @Override
    public Map<String, List<Attachment>> byMessages(String t, List<String> ids) {
        Map<String, List<Attachment>> out = new LinkedHashMap<>();
        if (ids.isEmpty()) return out;
        List<Object> args = new ArrayList<>(List.of(t));
        args.addAll(ids);
        jdbc.query("select " + META + " from patient_engagement.cm_attachment where tenant_id = ? and message_id in (" + String.join(",", Collections.nCopies(ids.size(), "?"))
                + ") order by uploaded_at, id", rs -> { Attachment a = map(rs); out.computeIfAbsent(a.messageId(), k -> new ArrayList<>()).add(a); }, args.toArray());
        return out;
    }

    @Override
    public int bind(String t, List<String> ids, String messageId, Instant at) {
        int n = 0;
        for (String id : ids)
            n += jdbc.update("update patient_engagement.cm_attachment set message_id = ?, bound_at = ? where tenant_id = ? and id = ? and message_id is null", messageId, ts(at), t, id);
        return n;
    }

    @Override
    public Optional<Policy> policy(String t) {
        return jdbc.query("select max_bytes, images_enabled, documents_enabled, max_per_message, share_patient_data, share_other, updated_by, updated_at, version"
                + " from patient_engagement.cm_attachment_settings where tenant_id = ?", (rs, i) -> new Policy(rs.getInt(1), rs.getBoolean(2), rs.getBoolean(3), rs.getInt(4),
                rs.getBoolean(5), rs.getBoolean(6), rs.getString(7), ts(rs.getTimestamp(8)), rs.getInt(9)), t).stream().findFirst();
    }

    @Override
    public void upsertPolicy(String t, Policy p) {
        jdbc.update("insert into patient_engagement.cm_attachment_settings (tenant_id, max_bytes, images_enabled, documents_enabled, max_per_message, share_patient_data, share_other,"
                + " updated_by, updated_at, version) values (?,?,?,?,?,?,?,?,?,?) on conflict (tenant_id) do update set max_bytes = excluded.max_bytes, images_enabled = excluded.images_enabled,"
                + " documents_enabled = excluded.documents_enabled, max_per_message = excluded.max_per_message, share_patient_data = excluded.share_patient_data,"
                + " share_other = excluded.share_other, updated_by = excluded.updated_by, updated_at = excluded.updated_at, version = excluded.version",
                t, p.maxBytes(), p.imagesEnabled(), p.documentsEnabled(), p.maxPerMessage(), p.sharePatientData(), p.shareOther(), p.updatedBy(), ts(p.updatedAt()), p.version());
    }
}
