package com.opeshealth.hospital_operations.infrastructure.sync;

import com.opeshealth.hospital_operations.api.EmergencyDtos.TriggerRequest;
import com.opeshealth.hospital_operations.application.EmergencyService;
import com.opeshealth.hospital_operations.application.OperationsException;
import com.opeshealth.hospital_operations.domain.Emergency.Code;
import com.opeshealth.platform.application.EntitySyncHandler;
import com.opeshealth.platform.application.SyncModuleGate;
import com.opeshealth.platform.application.SyncPayloads;
import com.opeshealth.platform.application.SyncRejectedException;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import tools.jackson.databind.json.JsonMapper;

/** Offline-sync handler for emergency broadcasts: CREATE-ONLY (trigger); the recordId is the idempotency key; DELETE refused (a broadcast is resolved, never removed). Service MUST use CallerTransaction. */
public final class EmergencySyncHandler implements EntitySyncHandler {
    private final EmergencyService service;
    private final JsonMapper mapper;
    private final TenantFeatureFlags flags;

    public EmergencySyncHandler(EmergencyService service, JsonMapper mapper, TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

    @Override public String entity() { return "emergency_broadcast"; }

    @Override
    public void apply(TenantContext ctx, Change c) {
        SyncModuleGate.require(flags, ctx, "api.hospital_operations");
        if ("DELETE".equals(c.action())) throw new SyncRejectedException("emergency broadcasts are resolved, not deleted");
        TriggerRequest in = SyncPayloads.parse(mapper, c.payloadJson(), TriggerRequest.class);
        Code code = SyncPayloads.vocab(in.codeType(), Code::fromDb, "codeType");
        SyncPayloads.run(() -> service.trigger(ctx, new EmergencyService.TriggerInput(in.facilityId(), code, in.title(), in.location(), in.wardId(), in.patientId(), in.patientName(), in.initiatorName(), in.initiatorRole(), in.notes()),
                "sync:emergency_broadcast:" + c.recordId()), OperationsException.class);
    }
}
