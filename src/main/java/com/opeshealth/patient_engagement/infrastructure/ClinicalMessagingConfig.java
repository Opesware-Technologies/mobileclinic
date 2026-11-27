package com.opeshealth.patient_engagement.infrastructure;

import com.opeshealth.patient_engagement.application.PatientDirectory;
import com.opeshealth.patient_engagement.application.SecureCommsRepository;
import com.opeshealth.patient_engagement.application.messaging.ChatAttachmentService;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingService;
import com.opeshealth.patient_engagement.application.messaging.MessagingPorts;
import com.opeshealth.patient_engagement.application.messaging.QuotedItemSource;
import com.opeshealth.patient_engagement.application.messaging.QuotedItems;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.PatientReadAudit;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantJob;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wiring of clinical secure messaging: quoted-item sources come from the owning modules (QuotedItemSource beans), directory from workforce, push from the platform. */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ClinicalMessagingConfig {
    @Bean
    QuotedItems quotedItems(ObjectProvider<QuotedItemSource> sources, TenantFeatureFlags flags, ObjectProvider<AuditRecorder> audit, ObjectProvider<PatientReadAudit> reads) {
        return new QuotedItems(sources.orderedStream().toList(), flags).withAudit(audit.getIfAvailable(() -> AuditRecorder.NONE), reads.getIfAvailable(() -> PatientReadAudit.NONE));
    }

    /** Health Chat files. Views and downloads in a patient chat go to the #356 disclosure log (ChatFileDisclosureRecorder) unless another MessagingPorts.Disclosure bean is provided. */
    @Bean
    ChatAttachmentService chatAttachmentService(TenantScopedTransactions tx, JdbcTemplate jdbc, IdempotencyKeys idem, Clock clock, ObjectProvider<AuditRecorder> audit,
                                                ObjectProvider<MessagingPorts.Disclosure> disclosure) {
        return new ChatAttachmentService(tx, new JdbcClinicalMessagingRepository(jdbc), new JdbcChatAttachmentRepository(jdbc), idem, clock)
                .withAudit(audit.getIfAvailable(() -> AuditRecorder.NONE)).withDisclosure(disclosure.getIfAvailable(() -> new com.opeshealth.patient_engagement.application.messaging.ChatFileDisclosureRecorder(new JdbcChatDisclosures(jdbc), clock)));
    }

    @Bean
    ClinicalMessagingService clinicalMessagingService(TenantScopedTransactions tx, JdbcTemplate jdbc, SecureCommsRepository comms, @Qualifier("engagementPatientDirectory") PatientDirectory patients,
            QuotedItems quotes, IdempotencyKeys idem, Clock clock, ObjectProvider<AuditRecorder> audit, ObjectProvider<com.opeshealth.workforce.application.StaffDirectory> staff,
            ObjectProvider<MessagingPorts.ChartFiling> chart, ObjectProvider<com.opeshealth.platform.application.push.StaffNotificationService> notifications,
            ObjectProvider<MessagingPorts.Worklist> worklist, ChatAttachmentService attachments,
            ObjectProvider<com.opeshealth.platform.application.access.ClinicalAccessPolicy> access) {
        var svc = new ClinicalMessagingService(tx, new JdbcClinicalMessagingRepository(jdbc), comms, patients, quotes, idem, clock)
                .withAudit(audit.getIfAvailable(() -> AuditRecorder.NONE)).withChart(chart.getIfAvailable()).withWorklist(worklist.getIfAvailable()).withDisclosures(new JdbcChatDisclosures(jdbc))
                .withClinicalAccess(access.getIfAvailable(() -> com.opeshealth.platform.application.access.ClinicalAccessPolicy.ROUTINE_ONLY));
        var dir = staff.getIfAvailable();
        if (dir != null) svc.withStaff(new MessagingPorts.StaffLookup() {
            public List<MessagingPorts.StaffEntry> search(TenantContext ctx, String q, String d, String t, int l) {
                return dir.messageable(ctx.tenantId(), q, d, t, ctx.allowedFacilityIds(), ctx.allowedFacilityIds().contains(TenantContext.ALL_FACILITIES), l).stream()
                        .map(m -> new MessagingPorts.StaffEntry(m.subjectId(), m.displayName(), m.title(), m.department(), m.staffNumber(), m.facilityId())).toList();
            }
            public Optional<MessagingPorts.StaffEntry> byActor(TenantContext ctx, String actor) {
                return dir.displayJoined(ctx.tenantId(), actor).map(s -> new MessagingPorts.StaffEntry(actor, s.displayName(), s.title(), null, null, null));
            }
            public Optional<MessagingPorts.StaffEntry> messageable(TenantContext ctx, String actor) {
                return dir.messageableSubject(ctx.tenantId(), actor, ctx.allowedFacilityIds(), ctx.allowedFacilityIds().contains(TenantContext.ALL_FACILITIES))
                        .map(m -> new MessagingPorts.StaffEntry(m.subjectId(), m.displayName(), m.title(), m.department(), m.staffNumber(), m.facilityId()));
            }
        });
        svc.withAttachments(attachments);
        var push = notifications.getIfAvailable();
        if (push != null) svc.withPush(push::push);
        return svc;
    }

    @Bean
    com.opeshealth.patient_engagement.application.messaging.ChatDisclosureReports chatDisclosureReports(TenantScopedTransactions tx, JdbcTemplate jdbc) {
        return new com.opeshealth.patient_engagement.application.messaging.ChatDisclosureReports(tx, new JdbcChatDisclosures(jdbc));
    }

    /** Health Chat disclosure log: a completed worklist item from a chat message (outbox outpatient_clinical.clinician_inbox_task.completed, source chat_message; or worklist.item.completed with chatMessageIds, CANCELLED = not_needed) resolves the share. */
    @Bean
    @ConditionalOnProperty(name = "opes.jobs.enabled", havingValue = "true")
    TenantJob chatDisclosureResolutionJob(ClinicalMessagingService service, TenantFeatureFlags flags) {
        return new TenantJob() {
            public String name() { return "patient_engagement.chat_disclosure_resolution"; }
            public int run(TenantContext ctx) { return flags.isEnabled(ctx, "api.secure_comms") ? service.resolveFromWorklist(ctx, 200) : 0; }
        };
    }

    /** Escalates unacknowledged urgent/STAT messages after the tenant-configured interval (runs only when opes.jobs.enabled; flag api.secure_comms). */
    @Bean
    @ConditionalOnProperty(name = "opes.jobs.enabled", havingValue = "true")
    TenantJob clinicalMessagingEscalationJob(ClinicalMessagingService service, TenantFeatureFlags flags) {
        return new TenantJob() {
            public String name() { return "patient_engagement.clinical_messaging_escalation"; }
            public int run(TenantContext ctx) { return flags.isEnabled(ctx, "api.secure_comms") ? service.escalateOverdue(ctx, 100) : 0; }
        };
    }
}
