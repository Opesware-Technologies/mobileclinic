package com.opeshealth.patient_engagement.application.messaging;

import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Optional;

/** Outbound ports of clinical messaging (implemented over other modules' PUBLIC application APIs, wired in infrastructure). */
public final class MessagingPorts {
    private MessagingPorts() {}

    /** Minimum-necessary staff directory entry: who can be messaged (staff with a login), never contact, licence or HR fields. */
    public record StaffEntry(String actorId, String displayName, String title, String department, String staffNumber, String facilityId) {}

    /** Facility/tenant-scoped staff directory (workforce). */
    public interface StaffLookup {
        List<StaffEntry> search(TenantContext ctx, String q, String department, String title, int limit);
        Optional<StaffEntry> byActor(TenantContext ctx, String actorId);
        /** The staff member {@code actorId} if the caller may message them (active staff with a login, caller's tenant + facility scope); empty otherwise (patients, unknown). */
        Optional<StaffEntry> messageable(TenantContext ctx, String actorId);
    }

    /** "Save to chart": files text into the patient record as a progress-note entry through the clinical module's own write service (its rules apply). Returns the note id. */
    public interface ChartFiling {
        String fileProgressNote(TenantContext ctx, String patientId, String text, String idempotencyKey);
    }

    /** Push with a generic, PHI-free key to the given actors (best effort, after commit). */
    public interface Push {
        void push(TenantContext ctx, List<String> actors, String messageKey);
        Push NONE = (ctx, actors, key) -> { };
    }

    /** A quoted reference on an acknowledged message (type, id, version-at-quote). */
    public record QuotedRef(String type, String id, String version) {}

    /** What a Health Chat acknowledgement tells the worklist (outpatient_clinical). {@code countsAsResultAck}: tenant setting chat_ack_counts_as_result_ack. */
    public record ChatAck(String messageId, String conversationId, String facilityId, String patientId, String priority, String template, List<QuotedRef> items,
                          boolean countsAsResultAck) {}

    /**
     * Per-person worklist: upserts the acknowledger's items for the actionable items the message quotes (and, for a lab result when the setting allows and the
     * acknowledger is entitled, records the result acknowledgement) inside the caller's transaction. Returns the worklist item ids (empty: FYI / plain message).
     */
    public interface Worklist {
        List<String> chatAcknowledged(TenantContext ctx, ChatAck ack);
        /**
         * The caller's own worklist items already linked to chat message {@code messageId} (open or closed), for a REPLAYED acknowledgement: nothing is
         * created or changed. An item since reassigned to someone else is not returned.
         */
        default List<String> linked(TenantContext ctx, String messageId) { return List.of(); }
        Worklist NONE = (ctx, ack) -> List.of();
    }

    /**
     * Disclosure log port: every view / download of a file in a chat that has a patient is reported here (who, which patient, which file, how).
     * Main has no disclosure log yet (feat/audit-trail, PR #356, is not merged): the default is a no-op and the audit trail still records every access.
     * When #356 lands, wire its disclosure recorder here in ClinicalMessagingConfig (one bean) - no change to the service. {@code purpose} is null until
     * the purpose-of-use semantics of #358/#356 exist on main.
     */
    public interface Disclosure {
        void disclosed(TenantContext ctx, String patientId, String facilityId, String attachmentId, String how, String purpose);
        Disclosure NONE = (ctx, patientId, facilityId, attachmentId, how, purpose) -> { };
    }
}
