package com.opeshealth.outpatient_clinical.infrastructure.sync;

import com.opeshealth.outpatient_clinical.api.OutpatientDtos;
import com.opeshealth.outpatient_clinical.api.OutpatientDtos.EncounterRequest;
import com.opeshealth.outpatient_clinical.api.OutpatientDtos.StatusRequest;
import com.opeshealth.outpatient_clinical.api.OutpatientDtos.TriageRequest;
import com.opeshealth.outpatient_clinical.application.EncounterService;
import com.opeshealth.outpatient_clinical.application.FollowUpService;
import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.application.TriageService;
import com.opeshealth.outpatient_clinical.domain.FollowUp;
import com.opeshealth.platform.application.EntitySyncHandler;
import com.opeshealth.platform.application.SyncRejectedException;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/**
 * Offline-sync handlers for outpatient_clinical (docs/SYNC_PROTOCOL.md). Payloads use the REST wire format. The services passed in MUST be built with
 * {@code CallerTransaction} (they run in the sync batch's transaction). Preconsults and encounters are create-only: the sync opId makes the call idempotent
 * (the recordId becomes the idempotency key), a repeated recordId with different content is rejected, and DELETE is refused (clinical records are not deleted).
 * Server-owned fields in a payload (ids, actor, timestamps, acuity) are ignored.
 */
public final class OutpatientSyncHandlers {
    private OutpatientSyncHandlers() {}

    public static List<EntitySyncHandler> of(TriageService triage, EncounterService encounters, FollowUpService followUps, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) {
        return List.of(new PreconsultHandler(triage, mapper, flags), new EncounterHandler(encounters, mapper, flags), new FollowUpHandler(followUps, mapper, flags));
    }

    private static <T> T parse(JsonMapper mapper, String json, Class<T> type) {
        try {
            return mapper.readValue(json, type);
        } catch (RuntimeException e) {
            throw new SyncRejectedException("invalid payload");
        }
    }

    private static void run(Runnable r) {
        try {
            r.run();
        } catch (OutpatientException e) {
            throw new SyncRejectedException(e.getMessage());
        } catch (IllegalArgumentException e) {
            throw new SyncRejectedException("invalid value");
        }
    }

    static final class PreconsultHandler implements EntitySyncHandler {
        private final TriageService service;
        private final JsonMapper mapper;
        private final com.opeshealth.platform.application.TenantFeatureFlags flags;

        PreconsultHandler(TriageService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "preconsult"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            com.opeshealth.platform.application.SyncModuleGate.require(flags, ctx, "api.outpatient_clinical");
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("clinical records cannot be deleted");
            TriageRequest in = parse(mapper, c.payloadJson(), TriageRequest.class);
            run(() -> service.record(ctx, OutpatientDtos.triage(in), "sync:preconsult:" + c.recordId()));
        }
    }

    static final class EncounterHandler implements EntitySyncHandler {
        private final EncounterService service;
        private final JsonMapper mapper;
        private final com.opeshealth.platform.application.TenantFeatureFlags flags;

        EncounterHandler(EncounterService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "encounter"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            com.opeshealth.platform.application.SyncModuleGate.require(flags, ctx, "api.outpatient_clinical");
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("clinical records cannot be deleted");
            EncounterRequest in = parse(mapper, c.payloadJson(), EncounterRequest.class);
            run(() -> service.record(ctx, OutpatientDtos.encounter(in), "sync:encounter:" + c.recordId()));
        }
    }

    static final class FollowUpHandler implements EntitySyncHandler {
        private final FollowUpService service;
        private final JsonMapper mapper;
        private final com.opeshealth.platform.application.TenantFeatureFlags flags;

        FollowUpHandler(FollowUpService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "follow_up"; }

        /** Only status updates sync (follow-ups are created by encounters or the bulk endpoint). The recordId is the server follow-up id. */
        @Override
        public void apply(TenantContext ctx, Change c) {
            com.opeshealth.platform.application.SyncModuleGate.require(flags, ctx, "api.outpatient_clinical");
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("follow-ups cannot be deleted");
            StatusRequest in = parse(mapper, c.payloadJson(), StatusRequest.class);
            if (in.status() == null || in.status().isBlank()) throw new SyncRejectedException("status is required");
            run(() -> service.updateStatus(ctx, c.recordId(), FollowUp.Status.fromDb(in.status()), in.note()));
        }
    }
}
