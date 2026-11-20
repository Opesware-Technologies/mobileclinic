package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.PatientReadAudit;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Asynchronous {@link PatientReadAudit} over {@code platform.sensitive_read_log}. The caller thread only captures ids + client headers and enqueues;
 * one daemon worker batch-inserts per tenant inside a tenant-bound transaction (forced RLS). When the queue is full the entry is written synchronously
 * (back-pressure, never a silent drop). {@link #flush()} drains everything (tests, shutdown).
 */
public class AsyncPatientReadAudit implements PatientReadAudit, AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(AsyncPatientReadAudit.class);
    public static final String CATEGORY = "patient_read";

    record Entry(TenantContext ctx, Read read, String channel, String deviceId, String appVersion, Instant at) {}

    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final BlockingQueue<Entry> queue;
    private final Thread worker;
    private volatile boolean running = true;
    private final java.util.concurrent.atomic.AtomicInteger inFlight = new java.util.concurrent.atomic.AtomicInteger();

    public AsyncPatientReadAudit(TenantScopedTransactions tx, JdbcTemplate jdbc, Clock clock, int capacity) {
        this.tx = tx; this.jdbc = jdbc; this.clock = clock;
        this.queue = new ArrayBlockingQueue<>(Math.max(16, capacity));
        this.worker = new Thread(this::loop, "patient-read-audit");
        this.worker.setDaemon(true);
        this.worker.start();
    }

    @Override
    public void record(TenantContext ctx, Read read) {
        if (ctx == null || read == null || read.recordId() == null) return;
        String[] client = clientHeaders();
        Entry e = new Entry(ctx, read, client[0], client[1], client[2], Instant.now(clock).truncatedTo(ChronoUnit.MICROS));
        inFlight.incrementAndGet();
        if (!queue.offer(e)) {
            inFlight.decrementAndGet();
            try { write(List.of(e)); } catch (RuntimeException ex) { LOG.error("patient read audit: synchronous write failed ({})", ex.getClass().getSimpleName()); }
        }
    }

    /** channel, device id, app version from the current HTTP request (ids only; trimmed and bounded). */
    static String[] clientHeaders() {
        try {
            var attrs = org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
            if (attrs instanceof org.springframework.web.context.request.ServletRequestAttributes s) {
                var req = s.getRequest();
                String app = bound(req.getHeader("X-App-Version"), 40), device = bound(req.getHeader("X-Device-Id"), 120);
                String channel = app != null || device != null ? "mobile" : (req.getHeader("X-API-Key") != null ? "api" : "web");
                return new String[] {channel, device, app};
            }
        } catch (RuntimeException ignored) { /* outside a request */ }
        return new String[] {null, null, null};
    }

    private static String bound(String v, int max) {
        if (v == null || v.isBlank()) return null;
        String t = v.trim().replaceAll("[^A-Za-z0-9._:+-]", "");
        return t.isEmpty() ? null : (t.length() > max ? t.substring(0, max) : t);
    }

    private void loop() {
        while (running || !queue.isEmpty()) {
            try {
                Entry first = queue.poll(200, TimeUnit.MILLISECONDS);
                if (first == null) continue;
                List<Entry> batch = new ArrayList<>(List.of(first));
                queue.drainTo(batch, 499);
                writeSafely(batch);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    private void writeSafely(List<Entry> batch) {
        try { writeOnce(batch); } finally { inFlight.addAndGet(-batch.size()); }
    }

    private void writeOnce(List<Entry> batch) {
        try { write(batch); }
        catch (RuntimeException ex) {
            // one retry per entry, so one bad row cannot lose the batch
            int lost = 0;
            for (Entry e : batch) { try { write(List.of(e)); } catch (RuntimeException ex2) { lost++; } }
            if (lost > 0) LOG.error("patient read audit: {} entr{} could not be written ({})", lost, lost == 1 ? "y" : "ies", ex.getClass().getSimpleName());
        }
    }

    private void write(List<Entry> batch) {
        Map<String, List<Entry>> byTenant = new LinkedHashMap<>();
        for (Entry e : batch) byTenant.computeIfAbsent(e.ctx().tenantId(), k -> new ArrayList<>()).add(e);
        for (var group : byTenant.values()) {
            tx.execute(group.get(0).ctx(), () -> {
                List<Object[]> rows = new ArrayList<>();
                for (Entry e : group) {
                    Read r = e.read();
                    String roles = String.join(",", new java.util.TreeSet<>(e.ctx().roles()));
                    if (roles.length() > 300) roles = roles.substring(0, 300);
                    rows.add(new Object[] {e.ctx().tenantId(), UUID.randomUUID().toString(), CATEGORY, cut(r.recordKind(), 60), cut(r.recordId(), 64), cut(r.patientId(), 64), e.ctx().actorId(), roles,
                            cut(r.facilityId(), 64), "list".equals(r.access()) ? "list" : "view", Timestamp.from(e.at()), e.channel(), e.deviceId(), e.appVersion(), cut(r.purpose(), 40), r.resultCount()});
                }
                jdbc.batchUpdate("insert into platform.sensitive_read_log (tenant_id, id, category, record_kind, record_id, patient_id, actor_id, actor_roles, facility_id, access, viewed_at, channel, device_id, app_version, purpose, result_count) "
                        + "values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", rows);
                return null;
            });
        }
    }

    private static String cut(String s, int n) { return s == null ? null : (s.length() > n ? s.substring(0, n) : s); }

    /** Waits until everything queued so far is written (bounded wait). */
    public void flush() {
        List<Entry> rest = new ArrayList<>();
        queue.drainTo(rest);
        if (!rest.isEmpty()) writeSafely(rest);
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (inFlight.get() > 0 && System.nanoTime() < until) {   // the worker is writing a batch it already took
            try { Thread.sleep(5); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); return; }
        }
    }

    @Override
    public void close() {
        running = false;
        worker.interrupt();
        flush();
    }
}
