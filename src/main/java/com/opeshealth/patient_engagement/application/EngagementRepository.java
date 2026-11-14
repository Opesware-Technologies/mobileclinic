package com.opeshealth.patient_engagement.application;

import com.opeshealth.patient_engagement.domain.Engagement.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction (RLS binds the tenant). */
public interface EngagementRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    void insertMessage(String tenantId, Message m);
    Optional<Message> findMessage(String tenantId, String id);
    Page<Message> messages(String tenantId, String channelId, Set<String> facilityScope, String cursor, int limit);

    void insertTemplate(String tenantId, Template t);
    Optional<Template> findTemplate(String tenantId, String id);
    boolean templateCodeExists(String tenantId, String code);
    Page<Template> templates(String tenantId, Category category, Boolean active, String cursor, int limit);

    void insertLog(String tenantId, SmsLog l);
    Optional<SmsLog> findLog(String tenantId, String id);
    Page<SmsLog> logs(String tenantId, String patientId, LogStatus status, Set<String> facilityScope, String cursor, int limit);
}
