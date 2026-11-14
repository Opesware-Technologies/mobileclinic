package com.opeshealth.inpatient_acute.infrastructure.sync;

import com.opeshealth.inpatient_acute.api.InpatientDtos.NursingNoteRequest;
import com.opeshealth.inpatient_acute.application.InpatientException;
import com.opeshealth.inpatient_acute.application.InpatientService;
import com.opeshealth.platform.application.EntitySyncHandler;
import com.opeshealth.platform.application.SyncPayloads;
import com.opeshealth.platform.application.SyncRejectedException;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/**
 * Offline-sync handler for inpatient nursing notes. APPEND-ONLY: a note is created once (the sync recordId is the idempotency key, so a replay returns the
 * original note and never appends a duplicate; different content under the same recordId is rejected), and UPDATE-style re-sends and DELETE are refused:
 * a nursing note is a clinical record that is never edited or removed. The payload is the REST body plus {@code admissionId} (the sync record has no URL):
 * {@code {"admissionId", "nurseName", "vitals", "observation", "interventions"}}. The nurse is the authenticated actor; server-owned fields are ignored.
 * The service MUST be built with {@code CallerTransaction}.
 */
public final class InpatientSyncHandlers {
    private InpatientSyncHandlers() {}

    public record NursingNoteSync(String admissionId, String nurseName, Object vitals, String observation, String interventions) {}

    public static List<EntitySyncHandler> of(InpatientService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { return List.of(new NursingNoteHandler(service, mapper, flags)); }

    /** Payload of an offline admission: the REST body. Bed occupancy is decided by the server under a row lock (D122). */
    public record AdmissionSync(String patientId, String bedId, String wardId, String provisionalDiagnosis, String admittedBy) {}

    /**
     * Admission handler (D122): CREATE-ONLY, the recordId is the idempotency key, DELETE refused (an admission is discharged, never deleted). Discharge, bed
     * cleaning and bed/ward configuration are not offline operations (they depend on current server state). Gated by {@code api.inpatient_acute}.
     */
    public static EntitySyncHandler admission(InpatientService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) {
        return new AdmissionHandler(service, mapper, flags);
    }

    static final class AdmissionHandler implements EntitySyncHandler {
        private final InpatientService service;
        private final JsonMapper mapper;
        private final com.opeshealth.platform.application.TenantFeatureFlags flags;

        AdmissionHandler(InpatientService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "admission"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            com.opeshealth.platform.application.SyncModuleGate.require(flags, ctx, "api.inpatient_acute");
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("clinical records cannot be deleted");
            AdmissionSync in = SyncPayloads.parse(mapper, c.payloadJson(), AdmissionSync.class);
            if (in.patientId() == null || in.patientId().isBlank() || in.bedId() == null || in.bedId().isBlank()) throw new SyncRejectedException("patientId and bedId are required");
            SyncPayloads.run(() -> service.admit(ctx, new InpatientService.AdmitInput(in.patientId(), in.bedId(), in.wardId(), in.provisionalDiagnosis(), in.admittedBy()), "sync:admission:" + c.recordId()),
                    InpatientException.class);
        }
    }

    static final class NursingNoteHandler implements EntitySyncHandler {
        private final InpatientService service;
        private final JsonMapper mapper;

        private final com.opeshealth.platform.application.TenantFeatureFlags flags;

        NursingNoteHandler(InpatientService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "nursing_note"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            com.opeshealth.platform.application.SyncModuleGate.require(flags, ctx, "api.inpatient_acute");
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("clinical records cannot be deleted");
            NursingNoteSync in = SyncPayloads.parse(mapper, c.payloadJson(), NursingNoteSync.class);
            if (in.admissionId() == null || in.admissionId().isBlank()) throw new SyncRejectedException("admissionId is required");
            String vitals;
            try {
                vitals = in.vitals() == null ? null : mapper.writeValueAsString(in.vitals());
            } catch (RuntimeException e) {
                throw new SyncRejectedException("invalid vitals");
            }
            SyncPayloads.run(() -> service.addNote(ctx, new InpatientService.NoteInput(in.admissionId(), in.nurseName(), vitals, in.observation(), in.interventions()), "sync:nursing_note:" + c.recordId()),
                    InpatientException.class);
        }
    }
}
