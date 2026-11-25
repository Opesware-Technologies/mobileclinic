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
