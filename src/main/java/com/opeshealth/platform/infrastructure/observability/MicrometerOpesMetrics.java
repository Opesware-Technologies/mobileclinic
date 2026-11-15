package com.opeshealth.platform.infrastructure.observability;

import com.opeshealth.platform.application.OpesMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Micrometer adapter for {@link OpesMetrics} (D270/D271). Tags are restricted to bounded enums, job names and sync entity types; there is no
 * tenant, facility, patient or actor tag. Free-text tag values are sanitised to a short identifier shape so nothing unexpected can leak.
 */
public class MicrometerOpesMetrics implements OpesMetrics {
    private static final Pattern SAFE = Pattern.compile("[a-z][a-z0-9_.-]{0,63}");

    private final MeterRegistry registry;
    private final Map<String, long[]> backlog = new ConcurrentHashMap<>(); // scopeKey -> {unpublished, oldestAgeSeconds}; never exported

    public MicrometerOpesMetrics(MeterRegistry registry) {
        this.registry = registry;
        Gauge.builder("opes.outbox.unpublished", backlog, m -> m.values().stream().mapToLong(v -> v[0]).sum())
                .description("Unpublished transactional-outbox events (sum over tenants last observed by the relay)").register(registry);
        Gauge.builder("opes.outbox.oldest_unpublished_age", backlog, m -> m.values().stream().mapToLong(v -> v[1]).max().orElse(0))
                .description("Age of the oldest unpublished outbox event (relay lag), max over tenants").baseUnit("seconds").register(registry);
        for (SyncRequest k : SyncRequest.values()) counter("opes.sync.requests", "kind", lower(k.name()));
        for (ApiKeyFailure r : ApiKeyFailure.values()) counter("opes.api_key.auth_failures", "reason", lower(r.name()));
        for (WebhookOutcome o : WebhookOutcome.values()) counter("opes.webhook.deliveries", "outcome", lower(o.name()));
        for (AuditVerification o : AuditVerification.values()) counter("opes.audit.verifications", "outcome", lower(o.name()));
        counter("opes.api_key.rate_limited");
        counter("opes.idempotency.replays");
    }

    private Counter counter(String name, String... tags) { return Counter.builder(name).tags(tags).register(registry); }

    private static String lower(String s) { return s.toLowerCase(Locale.ROOT); }

    /** Bounded identifier shape only (entity types, job names); anything else (ids, free text) collapses to "other". */
    static String safe(String v) {
        if (v == null) return "unknown";
        String s = lower(v);
        return SAFE.matcher(s).matches() && !s.matches(".*\\d{4,}.*") ? s : "other";
    }

    @Override public void syncRequest(SyncRequest kind) { counter("opes.sync.requests", "kind", lower(kind.name())).increment(); }

    @Override public void syncRecord(String entity, String status) {
        counter("opes.sync.records", "entity", safe(entity), "status", safe(status)).increment();
    }

    @Override public void jobRun(String job, long durationNanos, boolean failed) {
        String j = safe(job);
        String outcome = failed ? "failure" : "success";
        counter("opes.jobs.runs", "job", j, "outcome", outcome).increment();
        if (failed) counter("opes.jobs.failures", "job", j).increment();
        Timer.builder("opes.jobs.duration").tags("job", j, "outcome", outcome).register(registry).record(durationNanos, TimeUnit.NANOSECONDS);
    }

    @Override public void idempotencyReplay() { counter("opes.idempotency.replays").increment(); }

    @Override public void apiKeyFailure(ApiKeyFailure reason) {
        counter("opes.api_key.auth_failures", "reason", lower(reason.name())).increment();
        if (reason == ApiKeyFailure.RATE_LIMITED) counter("opes.api_key.rate_limited").increment();
    }

    @Override public void webhookDelivery(WebhookOutcome outcome) { counter("opes.webhook.deliveries", "outcome", lower(outcome.name())).increment(); }

    @Override public void auditVerification(AuditVerification outcome) { counter("opes.audit.verifications", "outcome", lower(outcome.name())).increment(); }

    @Override public void outboxBacklog(String scopeKey, long unpublished, long oldestAgeSeconds) {
        if (scopeKey == null) return;
        backlog.put(scopeKey, new long[] {Math.max(0, unpublished), Math.max(0, oldestAgeSeconds)});
    }
}
