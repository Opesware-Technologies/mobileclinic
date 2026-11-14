package com.opeshealth.patient_access.infrastructure.sync;

import com.opeshealth.patient_access.api.PatientAccessDtos;
import com.opeshealth.patient_access.api.PatientAccessDtos.PatientInput;
import com.opeshealth.patient_access.api.PatientAccessDtos.PolicyInput;
import com.opeshealth.patient_access.application.InsuranceService;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.EntitySyncHandler;
import com.opeshealth.platform.application.SyncRejectedException;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Offline-sync handlers for patient_access (docs/SYNC_PROTOCOL.md). Payloads use the same wire format as the REST API
 * (PatientAccessDtos). Server-owned fields (clinic number, verifier, timestamps, version) in a payload are ignored.
 */
public final class PatientAccessSyncHandlers {
    private PatientAccessSyncHandlers() {}

    public static List<EntitySyncHandler> of(PatientService patients, InsuranceService insurance, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) {
        return List.of(patient(patients, mapper, flags), policy(insurance, mapper, flags), verification(insurance, mapper, flags));
    }

    public static EntitySyncHandler patient(PatientService patients, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { return new PatientHandler(patients, mapper, flags); }

    public static EntitySyncHandler policy(InsuranceService insurance, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { return new PolicyHandler(insurance, mapper, flags); }

    public static EntitySyncHandler verification(InsuranceService insurance, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { return new VerificationHandler(insurance, mapper, flags); }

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
        } catch (PatientAccessException e) {
            throw new SyncRejectedException(e.getMessage());
        }
    }

    static final class PatientHandler implements EntitySyncHandler {
        private final PatientService service;
        private final JsonMapper mapper;
        private final com.opeshealth.platform.application.TenantFeatureFlags flags;

        PatientHandler(PatientService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "patient"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            com.opeshealth.platform.application.SyncModuleGate.require(flags, ctx, "api.patient_access");
            if ("DELETE".equals(c.action())) {
                run(() -> service.syncArchive(ctx, c.recordId()));
                return;
            }
            PatientInput in = parse(mapper, c.payloadJson(), PatientInput.class);
            String facility = c.facilityId() != null ? c.facilityId() : in.facilityId();
            run(() -> service.syncUpsert(ctx, c.recordId(), facility, PatientAccessDtos.toDraft(in)));
        }
    }

    static final class PolicyHandler implements EntitySyncHandler {
        private final InsuranceService service;
        private final JsonMapper mapper;
        private final com.opeshealth.platform.application.TenantFeatureFlags flags;

        PolicyHandler(InsuranceService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "insurance_policy"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            com.opeshealth.platform.application.SyncModuleGate.require(flags, ctx, "api.patient_access");
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("insurance policies cannot be deleted");
            PolicyInput in = parse(mapper, c.payloadJson(), PolicyInput.class);
            run(() -> service.syncEnroll(ctx, c.recordId(), in.patientId(), PatientAccessDtos.toDraft(in)));
        }
    }

    static final class VerificationHandler implements EntitySyncHandler {
        private final InsuranceService service;
        private final JsonMapper mapper;
        private final com.opeshealth.platform.application.TenantFeatureFlags flags;

        VerificationHandler(InsuranceService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "insurance_verification"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            com.opeshealth.platform.application.SyncModuleGate.require(flags, ctx, "api.patient_access");
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("verification log entries cannot be deleted");
            JsonNode n = parse(mapper, c.payloadJson(), JsonNode.class);
            String policyId = n.path("policyId").asString("");
            String reason = n.path("offlineOverrideReason").asString("");
            if (policyId.isBlank()) throw new SyncRejectedException("policyId is required");
            run(() -> service.syncOfflineVerification(ctx, c.recordId(), policyId, reason));
        }
    }
}
