package com.opeshealth.patient_engagement.infrastructure;

import com.opeshealth.patient_engagement.application.DeliveryRepository;
import com.opeshealth.patient_engagement.domain.Delivery.*;
import com.opeshealth.patient_engagement.domain.Engagement.Channel;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcDeliveryRepository implements DeliveryRepository {
    private final JdbcTemplate jdbc;

    public JdbcDeliveryRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    @Override
    public void insert(String t, String logId, Instant scheduledFor, Instant now) {
        jdbc.update("insert into patient_engagement.notification_delivery (tenant_id, log_id, status, attempts, scheduled_for, next_attempt_at, created_at, updated_at) values (?,?,'queued',0,?,?,?,?) on conflict do nothing",
                t, logId, ts(scheduledFor), ts(scheduledFor == null ? now : scheduledFor), ts(now), ts(now));
    }

    @Override
    public int enqueueMissing(String t, Instant now) {
        return jdbc.update("insert into patient_engagement.notification_delivery (tenant_id, log_id, status, attempts, next_attempt_at, created_at, updated_at) "
                + "select l.tenant_id, l.id, 'queued', 0, l.created_at, ?, ? from patient_engagement.sms_log l where l.tenant_id = ? and l.status = 'queued' "
                + "and not exists (select 1 from patient_engagement.notification_delivery d where d.tenant_id = l.tenant_id and d.log_id = l.id)", ts(now), ts(now), t);
    }

    @Override
    public List<Due> due(String t, Instant now, int limit) {
        return jdbc.query("select d.log_id, l.facility_id, l.channel, l.phone, l.message, l.template_code, d.attempts, d.next_attempt_at from patient_engagement.notification_delivery d "
                + "join patient_engagement.sms_log l on l.tenant_id = d.tenant_id and l.id = d.log_id where d.tenant_id = ? and d.status = 'queued' and d.next_attempt_at <= ? "
                + "order by d.next_attempt_at, d.log_id limit ? for update of d skip locked",
                (rs, n) -> new Due(rs.getString("log_id"), rs.getString("facility_id"), Channel.fromDb(rs.getString("channel")), rs.getString("phone"), rs.getString("message"), rs.getString("template_code"),
                        rs.getInt("attempts"), rs.getTimestamp("next_attempt_at").toInstant()), t, ts(now), limit);
    }

    @Override
    public void save(String t, String logId, Next n, Instant now) {
        jdbc.update("update patient_engagement.notification_delivery set status = ?, attempts = ?, next_attempt_at = ?, last_error = ?, provider_ref = ?, updated_at = ? where tenant_id = ? and log_id = ?",
                n.status().db(), n.attempts(), ts(n.nextAttemptAt()), n.lastError(), n.providerRef(), ts(now), t, logId);
        if (n.status() != Status.QUEUED) jdbc.update("update patient_engagement.sms_log set status = ? where tenant_id = ? and id = ?", n.status().db(), t, logId);
    }

    @Override
    public Optional<State> find(String t, String logId) {
        return jdbc.query("select log_id, status, attempts, scheduled_for, next_attempt_at, last_error, provider_ref, created_at, updated_at, receipt_at from patient_engagement.notification_delivery where tenant_id = ? and log_id = ?",
                (rs, n) -> new State(rs.getString("log_id"), Status.fromDb(rs.getString("status")), rs.getInt("attempts"), rs.getTimestamp("scheduled_for") == null ? null : rs.getTimestamp("scheduled_for").toInstant(),
                        rs.getTimestamp("next_attempt_at").toInstant(), rs.getString("last_error"), rs.getString("provider_ref"), rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(), rs.getTimestamp("receipt_at") == null ? null : rs.getTimestamp("receipt_at").toInstant()), t, logId).stream().findFirst();
    }

    @Override
    public void saveReceipt(String t, String logId, Status status, String reason, Instant now, String actor) {
        jdbc.update("update patient_engagement.notification_delivery set status = ?, last_error = ?, receipt_at = ?, receipt_by = ?, updated_at = ? where tenant_id = ? and log_id = ?",
                status.db(), reason, ts(now), actor, ts(now), t, logId);
        jdbc.update("update patient_engagement.sms_log set status = ? where tenant_id = ? and id = ?", status.db(), t, logId);
    }
}
