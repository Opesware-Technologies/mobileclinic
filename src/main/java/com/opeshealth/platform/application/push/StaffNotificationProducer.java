package com.opeshealth.platform.application.push;

import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Background producer of the staff notification feed (runs as the system identity, per tenant with api.mobile_practitioner ON):
 * <pre>
 * lab result released/recorded  -> ordering clinician (critical: result.critical_available, + nurses of the facility when the patient is admitted)
 * imaging study completed       -> ordering clinician
 * inbox task created            -> assignee
 * referral requested            -> clinicians of the receiving facility
 * payslip submitted             -> admin and accountant approvers (never the submitter)
 * eMAR dose overdue             -> nurses of the dose's facility (clinic eMAR window; nothing when unconfigured)
 * NEWS2 escalation (C-10)       -> responsible clinician: the admitting clinician when the patient is admitted, else the clinicians of the facility
 *                                  (only for the triggers the clinic configured to notify; never the nurse who recorded the vitals)
 * </pre>
 * Exactly one entry per (recipient, source fact): dedupe key + unique index, so re-reading a lookback window is harmless and only NEW entries are pushed.
 */
public class StaffNotificationProducer {
    public static final String SYSTEM_ROLE = "system";

    public interface Cursors {
        record Position(Instant at, String id) {}
        Optional<Position> get(String tenantId, String source);
        void save(String tenantId, String source, Position p, Instant now);
    }

    private final TenantScopedTransactions tx;
    private final NotificationSources sources;
    private final Cursors cursors;
    private final StaffNotificationService.Repository repo;
    private final StaffNotificationService feed;
    private final Clock clock;
    private final long lookbackSeconds;

    public StaffNotificationProducer(TenantScopedTransactions tx, NotificationSources sources, Cursors cursors, StaffNotificationService.Repository repo, StaffNotificationService feed,
                                     Clock clock, long lookbackSeconds) {
        this.tx = tx; this.sources = sources; this.cursors = cursors; this.repo = repo; this.feed = feed; this.clock = clock; this.lookbackSeconds = Math.max(0, lookbackSeconds);
    }

    /** @return number of new feed entries. */
    public int run(TenantContext ctx, int limit) {
        if (!ctx.hasRole(SYSTEM_ROLE)) throw new Failure(Kind.FORBIDDEN, "the notification producer runs as the system identity");
        int created = 0;
        for (String source : NotificationSources.SOURCES) created += drain(ctx, source, Math.max(1, Math.min(limit, 500)));
        return created;
    }

    private int drain(TenantContext ctx, String source, int limit) {
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        var start = tx.execute(ctx, () -> cursors.get(ctx.tenantId(), source));
        Instant at = start.map(p -> p.at().minusSeconds(lookbackSeconds)).orElse(null);
        String id = start.isPresent() ? "" : null;
        Cursors.Position max = start.orElse(null);
        Map<String, List<String>> pushes = new LinkedHashMap<>();   // message key -> recipients of NEW entries
        int created = 0;
        for (int page = 0; page < 20; page++) {
            Instant fa = at; String fi = id;
            List<NotificationSources.Item> items = tx.execute(ctx, () -> sources.after(ctx.tenantId(), source, fa, fi, limit, now));
            if (items.isEmpty()) break;
            for (NotificationSources.Item item : items) {
                List<String[]> fresh = tx.execute(ctx, () -> {
                    List<String[]> out = new ArrayList<>();
                    for (var s : item.signals())
                        for (String r : s.recipients()) {
                            var e = new StaffNotificationService.Entry(UUID.randomUUID().toString(), r, s.facilityId(), s.category(), s.messageKey(), s.refType(), s.refId(), now, null, 1);
                            if (repo.insertDeduped(ctx.tenantId(), e, s.dedupeKey())) out.add(new String[] {s.messageKey(), r});
                        }
                    return out;
                });
                for (String[] f : fresh) pushes.computeIfAbsent(f[0], k -> new ArrayList<>()).add(f[1]);
                created += fresh.size();
                at = item.at(); id = item.id();
                if (max == null || item.at().isAfter(max.at()) || (item.at().equals(max.at()) && item.id().compareTo(max.id()) > 0)) max = new Cursors.Position(item.at(), item.id());
            }
            if (items.size() < limit) break;
        }
        if (max != null && (start.isEmpty() || !start.get().equals(max))) {
            Cursors.Position m = max;
            tx.execute(ctx, () -> { cursors.save(ctx.tenantId(), source, m, now); return null; });
        }
        pushes.forEach((key, recipients) -> feed.push(ctx, recipients, key));
        return created;
    }
}
