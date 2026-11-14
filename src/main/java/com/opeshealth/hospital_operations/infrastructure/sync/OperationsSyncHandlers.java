package com.opeshealth.hospital_operations.infrastructure.sync;

import com.opeshealth.hospital_operations.api.OperationsDtos.BookingRequest;
import com.opeshealth.hospital_operations.application.OperationsException;
import com.opeshealth.hospital_operations.application.OperationsService;
import com.opeshealth.platform.application.EntitySyncHandler;
import com.opeshealth.platform.application.SyncPayloads;
import com.opeshealth.platform.application.SyncRejectedException;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/**
 * Offline-sync handler for resource bookings. CREATE-ONLY: the sync recordId is the idempotency key (a replay returns the original booking, different content
 * under the same recordId is rejected). The server decides: a booking that overlaps an active booking of the same resource is rejected with its reason (the
 * client must pick another slot), which is the point of making the server the arbiter of a shared calendar. A booking is cancelled (with a reason, through the
 * REST API), never deleted, so DELETE is refused. The service MUST be built with {@code CallerTransaction}.
 */
public final class OperationsSyncHandlers {
    private OperationsSyncHandlers() {}

    public static List<EntitySyncHandler> of(OperationsService service, JsonMapper mapper) { return List.of(new BookingHandler(service, mapper)); }

    private static Instant instant(String v, String what) {
        if (v == null || v.isBlank()) return null;
        try {
            return OffsetDateTime.parse(v).toInstant();
        } catch (RuntimeException e) {
            throw new SyncRejectedException("invalid " + what + " (ISO-8601 with offset)");
        }
    }

    static final class BookingHandler implements EntitySyncHandler {
        private final OperationsService service;
        private final JsonMapper mapper;

        BookingHandler(OperationsService service, JsonMapper mapper) { this.service = service; this.mapper = mapper; }

        @Override public String entity() { return "resource_booking"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("bookings are cancelled, not deleted");
            BookingRequest in = SyncPayloads.parse(mapper, c.payloadJson(), BookingRequest.class);
            Instant start = instant(in.startTime(), "startTime"), end = instant(in.endTime(), "endTime");
            SyncPayloads.run(() -> service.book(ctx, new OperationsService.BookingInput(in.resourceId(), in.purpose(), in.patientId(), start, end), "sync:resource_booking:" + c.recordId()),
                    OperationsException.class);
        }
    }
}
