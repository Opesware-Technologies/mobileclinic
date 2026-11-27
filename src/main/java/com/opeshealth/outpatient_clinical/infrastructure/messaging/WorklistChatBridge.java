package com.opeshealth.outpatient_clinical.infrastructure.messaging;

import com.opeshealth.outpatient_clinical.application.mobile.PractitionerService;
import com.opeshealth.outpatient_clinical.application.worklist.WorklistService;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.Priority;
import com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem.LinkType;
import com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem.Origin;
import com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem.SourceType;
import com.opeshealth.patient_engagement.application.messaging.MessagingPorts;
import com.opeshealth.platform.domain.TenantContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Health Chat acknowledgement -> worklist (implements the messaging module's outbound port over this module's own services). Actionable = a quoted lab result,
 * imaging report, prescription, referral or task, or a handover-note template; anything else (FYI, plain text, other quotes) creates nothing.
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class WorklistChatBridge {
    static final Map<String, SourceType> ACTIONABLE = Map.of("lab_result", SourceType.LAB_RESULT, "imaging_report", SourceType.IMAGING_RESULT,
            "prescription", SourceType.PRESCRIPTION, "referral", SourceType.REFERRAL, "task", SourceType.TASK);

    @Bean
    MessagingPorts.Worklist chatWorklist(ObjectProvider<WorklistService> worklist, ObjectProvider<PractitionerService> practitioner) {
        return (ctx, ack) -> of(worklist.getObject(), practitioner.getIfAvailable()).chatAcknowledged(ctx, ack);
    }

    public static MessagingPorts.Worklist of(WorklistService worklist, PractitionerService practitioner) {
        return (ctx, ack) -> {
            List<String> ids = new ArrayList<>();
            Priority prio = "stat".equals(ack.priority()) ? Priority.CRITICAL : "urgent".equals(ack.priority()) ? Priority.HIGH : Priority.ROUTINE;
            for (MessagingPorts.QuotedRef r : ack.items()) {
                SourceType st = ACTIONABLE.get(r.type());
                if (st == null) continue;
                String patient = ack.patientId(), facility = ack.facilityId();
                if (st == SourceType.LAB_RESULT && practitioner != null) {
                    var lab = practitioner.labResultContext(ctx, r.id());
                    if (lab.isPresent()) { patient = lab.get()[0]; if (facility == null) facility = lab.get()[1]; }
                    // entitled clinicians only, and only when the quote is of the CURRENT order version (a stale quote links the item but is no result ack); no-op otherwise
                    if (ack.countsAsResultAck()) practitioner.acknowledgeFromChat(ctx, r.id(), ack.messageId(), r.version());
                }
                if (patient == null) continue;   // nothing to attach the item to
                ids.add(upsert(worklist, ctx, ack, st, r.id(), r.version(), patient, facility, prio));
            }
            if ("handover_note".equals(ack.template()) && ack.patientId() != null)
                ids.add(upsert(worklist, ctx, ack, SourceType.HANDOVER_ITEM, ack.messageId(), null, ack.patientId(), ack.facilityId(), prio));
            return ids.stream().distinct().toList();
        };
    }

    private static String upsert(WorklistService w, TenantContext ctx, MessagingPorts.ChatAck ack, SourceType st, String id, String version, String patient, String facility, Priority p) {
        return w.upsert(ctx, new WorklistService.Upsert(facility, patient, st, id, version, Origin.CHAT, p, ack.conversationId(), ack.messageId(), LinkType.CHAT_MESSAGE, ack.messageId())).id();
    }
}
