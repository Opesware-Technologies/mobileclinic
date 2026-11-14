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

    public static List<EntitySyncHandler> of(InpatientService service, JsonMapper mapper) { return List.of(new NursingNoteHandler(service, mapper)); }

    static final class NursingNoteHandler implements EntitySyncHandler {
        private final InpatientService service;
        private final JsonMapper mapper;

        NursingNoteHandler(InpatientService service, JsonMapper mapper) { this.service = service; this.mapper = mapper; }

        @Override public String entity() { return "nursing_note"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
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
