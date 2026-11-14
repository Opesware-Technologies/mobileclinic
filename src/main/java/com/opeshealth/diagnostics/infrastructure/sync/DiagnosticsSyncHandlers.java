package com.opeshealth.diagnostics.infrastructure.sync;

import com.opeshealth.diagnostics.api.DiagnosticsDtos.LabOrderRequest;
import com.opeshealth.diagnostics.api.DiagnosticsDtos.RadiologyRequest;
import com.opeshealth.diagnostics.application.DiagnosticsException;
import com.opeshealth.diagnostics.application.LabService;
import com.opeshealth.diagnostics.application.RadiologyService;
import com.opeshealth.diagnostics.domain.LabOrder;
import com.opeshealth.diagnostics.domain.RadiologyStudy;
import com.opeshealth.platform.application.EntitySyncHandler;
import com.opeshealth.platform.application.SyncPayloads;
import com.opeshealth.platform.application.SyncRejectedException;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/**
 * Offline-sync handlers for diagnostics (docs/SYNC_PROTOCOL.md). Payloads use the REST wire format. The services passed in MUST be built with
 * {@code CallerTransaction} (they run in the sync batch's transaction). Lab orders and radiology orders are CREATE-ONLY: the recordId is the idempotency key
 * (a replay with the same content returns the original order; a different content under the same recordId is rejected) and DELETE is refused (clinical
 * records are never deleted). Results, specimen steps, completion and cancellation are not offline operations: they go through the REST API, which checks
 * the order's current state. Server-owned fields in a payload (ids, accession/study numbers, requester, timestamps) are ignored.
 */
public final class DiagnosticsSyncHandlers {
    private DiagnosticsSyncHandlers() {}

    /** Per-tenant module flag; OFF => every change is rejected (D160, intentional behaviour change of D121). */
    public static final String FLAG = "api.diagnostics";

    public static List<EntitySyncHandler> of(LabService labs, RadiologyService radiology, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) {
        return List.of(new LabOrderHandler(labs, mapper, flags), new RadiologyOrderHandler(radiology, mapper, flags));
    }

    static final class LabOrderHandler implements EntitySyncHandler {
        private final LabService service;
        private final JsonMapper mapper;
        private final com.opeshealth.platform.application.TenantFeatureFlags flags;

        LabOrderHandler(LabService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "lab_order"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            com.opeshealth.platform.application.SyncModuleGate.require(flags, ctx, FLAG);
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("clinical records cannot be deleted");
            LabOrderRequest in = SyncPayloads.parse(mapper, c.payloadJson(), LabOrderRequest.class);
            SyncPayloads.run(() -> service.order(ctx, new LabService.OrderInput(in.patientId(), SyncPayloads.vocab(in.testCategory(), LabOrder.Category::fromDb, "testCategory"), in.testName(),
                    SyncPayloads.vocab(in.specimenType(), LabOrder.SpecimenType::fromDb, "specimenType"), SyncPayloads.vocab(in.specimenStatus(), LabOrder.SpecimenStatus::fromDb, "specimenStatus"),
                    SyncPayloads.vocab(in.urgency(), LabOrder.Urgency::fromDb, "urgency"), in.clinicalIndication(), in.requestedBy()), "sync:lab_order:" + c.recordId()), DiagnosticsException.class);
        }
    }

    static final class RadiologyOrderHandler implements EntitySyncHandler {
        private final RadiologyService service;
        private final JsonMapper mapper;
        private final com.opeshealth.platform.application.TenantFeatureFlags flags;

        RadiologyOrderHandler(RadiologyService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "radiology_study"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            com.opeshealth.platform.application.SyncModuleGate.require(flags, ctx, FLAG);
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("clinical records cannot be deleted");
            RadiologyRequest in = SyncPayloads.parse(mapper, c.payloadJson(), RadiologyRequest.class);
            SyncPayloads.run(() -> service.order(ctx, in.patientId(), SyncPayloads.vocab(in.studyType(), RadiologyStudy.Type::fromDb, "studyType"), in.bodyPart(), "sync:radiology_study:" + c.recordId()),
                    DiagnosticsException.class);
        }
    }
}
