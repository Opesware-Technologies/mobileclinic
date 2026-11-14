package com.opeshealth.patient_engagement.infrastructure.sync;

import com.opeshealth.patient_engagement.api.EngagementDtos.MessageRequest;
import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.EngagementService;
import com.opeshealth.platform.application.EntitySyncHandler;
import com.opeshealth.platform.application.SyncPayloads;
import com.opeshealth.platform.application.SyncRejectedException;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/**
 * Offline-sync handler for staff chat messages. APPEND-ONLY: a message is created once (a replay of the same recordId is a version conflict in the platform
 * sync_records table, a replay of the same opId is a duplicate) and is never edited or deleted, so DELETE is refused. Sender id and timestamp are server-owned
 * (taken from the authenticated actor and the server clock); only the channel, text and display name come from the client. Templates and the notification log are
 * admin/dispatch concerns and are not synced. The service MUST be built with {@code CallerTransaction}.
 */
public final class EngagementSyncHandlers {
    private EngagementSyncHandlers() {}

    public static List<EntitySyncHandler> of(EngagementService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { return List.of(new ChatMessageHandler(service, mapper, flags)); }

    static final class ChatMessageHandler implements EntitySyncHandler {
        private final EngagementService service;
        private final JsonMapper mapper;
        private final com.opeshealth.platform.application.TenantFeatureFlags flags;

        ChatMessageHandler(EngagementService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "chat_message"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            com.opeshealth.platform.application.SyncModuleGate.require(flags, ctx, "api.patient_engagement");
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("chat messages are append-only and cannot be deleted");
            MessageRequest in = SyncPayloads.parse(mapper, c.payloadJson(), MessageRequest.class);
            // the change's facility (already access-checked by SyncService) wins over a payload facility so a message cannot be filed elsewhere
            SyncPayloads.run(() -> service.sendMessage(ctx, c.facilityId(), in.channelId(), in.text(), in.senderName()), EngagementException.class);
        }
    }
}
