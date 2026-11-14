package com.opeshealth.governance.infrastructure.sync;

import com.opeshealth.governance.application.FormService;
import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.platform.application.EntitySyncHandler;
import com.opeshealth.platform.application.SyncPayloads;
import com.opeshealth.platform.application.SyncRejectedException;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/**
 * Offline-sync handler for governance form submissions. CREATE-ONLY and sealed: the service validates the values against the published version, locks the
 * submission to that version and computes the tamper-evidence seal on the server (a client-supplied seal, id, actor or timestamp is ignored). The sync recordId is
 * the idempotency key; DELETE is refused (a submission is a clinical record). Form definitions, terminology, rules and change requests are admin-only and are NOT
 * synced. The service MUST be built with {@code CallerTransaction}.
 */
public final class GovernanceSyncHandlers {
    private GovernanceSyncHandlers() {}

    /** Wire format of a synced submission (the REST path carries formId in the URL; offline it is part of the payload). */
    public record SubmissionPayload(String formId, String patientId, Map<String, Object> values) {}

    public static List<EntitySyncHandler> of(FormService forms, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { return List.of(new SubmissionHandler(forms, mapper, flags)); }

    static final class SubmissionHandler implements EntitySyncHandler {
        private final FormService forms;
        private final JsonMapper mapper;
        private final com.opeshealth.platform.application.TenantFeatureFlags flags;

        SubmissionHandler(FormService forms, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { this.forms = forms; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "form_submission"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            com.opeshealth.platform.application.SyncModuleGate.require(flags, ctx, "api.governance");
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("clinical records cannot be deleted");
            SubmissionPayload in = SyncPayloads.parse(mapper, c.payloadJson(), SubmissionPayload.class);
            if (in.formId() == null || in.formId().isBlank()) throw new SyncRejectedException("formId is required");
            SyncPayloads.run(() -> forms.submit(ctx, in.formId(), in.patientId(), in.values(), "sync:form_submission:" + c.recordId()), GovernanceException.class);
        }
    }
}
