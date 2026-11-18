package com.opeshealth.patient_engagement.infrastructure;

import com.opeshealth.patient_engagement.application.DeliveryReceiptService.ReceiptRepository;
import com.opeshealth.patient_engagement.application.OptOutHonouringProvider.OptOutLookup;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC receipt store; every statement carries the tenant first and runs inside the tenant transaction (forced RLS). */
public class JdbcDeliveryReceiptRepository implements ReceiptRepository {
    /** Actor stored on a receipt-driven transition (module 92 requires receipt_at + receipt_by on 'delivered'). */
    public static final String RECEIPT_ACTOR = "system:message-provider";
    private final JdbcTemplate jdbc;

    public JdbcDeliveryReceiptRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public boolean recordEvent(String t, String eventKey, String providerRef, String status, Instant now) {
        return jdbc.update("insert into patient_engagement.delivery_receipt (tenant_id, event_key, provider_ref, status, received_at) values (?,?,?,?,?) on conflict do nothing", t, eventKey, providerRef, status, Timestamp.from(now)) == 1;
    }

    @Override
    public Optional<String> findLogByProviderRef(String t, String providerRef) {
        return jdbc.queryForList("select log_id from patient_engagement.notification_delivery where tenant_id = ? and provider_ref = ? limit 1", String.class, t, providerRef).stream().findFirst();
    }

    @Override
    public boolean markDelivered(String t, String logId, Instant now) {
        if (jdbc.update("update patient_engagement.notification_delivery set status = 'delivered', last_error = null, receipt_at = ?, receipt_by = ?, updated_at = ? where tenant_id = ? and log_id = ? and status = 'sent'", Timestamp.from(now), RECEIPT_ACTOR, Timestamp.from(now), t, logId) != 1) return false;
        jdbc.update("update patient_engagement.sms_log set status = 'delivered' where tenant_id = ? and id = ?", t, logId);
        return true;
    }

    @Override
    public boolean markFailed(String t, String logId, String code, Instant now) {
        String c = code.length() > 200 ? code.substring(0, 200) : code;
        if (jdbc.update("update patient_engagement.notification_delivery set status = 'failed', last_error = ?, receipt_at = ?, receipt_by = ?, updated_at = ? where tenant_id = ? and log_id = ? and status = 'sent'", c, Timestamp.from(now), RECEIPT_ACTOR, Timestamp.from(now), t, logId) != 1) return false;
        jdbc.update("update patient_engagement.sms_log set status = 'failed' where tenant_id = ? and id = ?", t, logId);
        return true;
    }

    @Override
    public Optional<String> statusOf(String t, String logId) {
        return jdbc.queryForList("select status from patient_engagement.notification_delivery where tenant_id = ? and log_id = ?", String.class, t, logId).stream().findFirst();
    }

    /** Opt-out lookup for {@code OptOutHonouringProvider}: is there an ACTIVE opt-out for the patient of this dispatch on this channel? */
    public OptOutLookup optOutLookup() {
        return (logId, channel) -> jdbc.queryForObject("select exists (select 1 from patient_engagement.sms_log l join patient_engagement.contact_optout o on o.tenant_id = l.tenant_id and o.patient_id = l.patient_id "
                + "and o.channel = ? and o.revoked_at is null where l.tenant_id = current_setting('app.tenant_id', true) and l.id = ?)", Boolean.class, channel.db(), logId);
    }
}
