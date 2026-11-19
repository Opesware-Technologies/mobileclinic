package com.opeshealth.patient_access.application.mobile;

import com.opeshealth.platform.application.OutboxReader;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantJob;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;

/**
 * S-21: revokes a patient's wristband when the patient is discharged. Consumes the inpatient discharge event from the outbox (through the platform
 * {@link OutboxReader}; no foreign table is read). Only codes issued at or before the discharge instant are revoked, so re-reading events (the read
 * restarts {@code lookback} before the stored offset to survive out-of-order commits) never revokes a band issued for a later admission.
 * Runs only when api.mobile_practitioner is ON for the tenant.
 */
public class WristbandDischargeJob implements TenantJob {
    public static final String T_DISCHARGED = "inpatient_acute.admission.discharged";
    public static final String FLAG = "api.mobile_practitioner";

    /** Offset port (patient_access.wristband_discharge_cursor). */
    public interface Cursor {
        record Position(Instant at, String eventId) {}
        java.util.Optional<Position> get(String tenantId);
        void put(String tenantId, Position p, Instant now);
    }

    private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.builder().build();

    private final TenantScopedTransactions tx;
    private final OutboxReader outbox;
    private final Cursor cursor;
    private final PatientBannerService service;
    private final TenantFeatureFlags flags;
    private final int batch;
    private final long lookbackSeconds;
    private final java.time.Clock clock;

    public WristbandDischargeJob(TenantScopedTransactions tx, OutboxReader outbox, Cursor cursor, PatientBannerService service, TenantFeatureFlags flags, int batch, long lookbackSeconds, java.time.Clock clock) {
        this.tx = tx; this.outbox = outbox; this.cursor = cursor; this.service = service; this.flags = flags; this.batch = Math.max(1, batch); this.lookbackSeconds = Math.max(0, lookbackSeconds); this.clock = clock;
    }

    @Override public String name() { return "patient_access.wristband_discharge"; }

    @Override
    public int run(TenantContext ctx) {
        if (flags != null && !flags.isEnabled(ctx, FLAG)) return 0;
        var pos = tx.execute(ctx, () -> cursor.get(ctx.tenantId()));
        Instant from = pos.map(p -> p.at().minusSeconds(lookbackSeconds)).orElse(null);
        List<OutboxReader.Event> events = outbox.after(ctx, T_DISCHARGED, from, from == null ? null : "", batch);
        if (events.isEmpty()) return 0;
        return tx.execute(ctx, () -> {
            int revoked = 0;
            for (var e : events) {
                String patientId = null; Instant dischargedAt = e.occurredAt();
                try {
                    var n = JSON.readTree(e.payloadJson());
                    if (n.hasNonNull("patientId")) patientId = n.get("patientId").asString();
                    if (n.hasNonNull("dischargedAt")) { try { dischargedAt = Instant.parse(n.get("dischargedAt").asString()); } catch (RuntimeException ignored) { /* occurredAt */ } }
                } catch (RuntimeException ignored) { continue; }
                revoked += service.revokeOnDischargeJoined(ctx, patientId, dischargedAt);
            }
            var last = events.get(events.size() - 1);
            Instant lastAt = last.occurredAt();
            if (pos.isEmpty() || lastAt.isAfter(pos.get().at())) cursor.put(ctx.tenantId(), new Cursor.Position(lastAt, last.eventId()), Instant.now(clock));
            return revoked;
        });
    }
}
