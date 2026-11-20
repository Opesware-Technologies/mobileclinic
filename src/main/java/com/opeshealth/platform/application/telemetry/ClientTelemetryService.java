package com.opeshealth.platform.application.telemetry;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.ratelimit.RateLimiter;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * POST /api/v1/platform/my-telemetry: what the app reports about itself (push opened, OTA update applied, app version, screenshot detected) for the caller's
 * OWN registered device (platform.push_device). Stored in platform.client_telemetry with source = 'client', NOT in the audit hash chain. Strict schema:
 * per-type allowed fields, every value a code/id/version, no free text. Rate-limited per actor. screenshot_detected is also audited as
 * CHAT_SCREENSHOT_DETECTED (hash chain) because it is a possible leak of patient data.
 */
public class ClientTelemetryService {
    public static final Set<String> ROLES = Set.of("admin", "clinician", "triage_nurse", "pharmacist", "lab_technician", "cashier", "radiographer", "hr_payroll", "accountant",
            "auditor", "patient");
    public static final Map<String, Set<String>> FIELDS = Map.of(
            "push_opened", Set.of("messageKey"),
            "ota_applied", Set.of("updateId", "runtimeVersion", "channel"),
            "app_version", Set.of(),
            "screenshot_detected", Set.of("screen", "conversationId"));
    public static final Set<String> COMMON = Set.of("eventType", "deviceId", "appVersion", "platform", "clientTime");
    private static final Map<String, Pattern> PATTERNS = Map.of(
            "deviceId", Pattern.compile("^[A-Za-z0-9._:-]{1,128}$"), "appVersion", Pattern.compile("^[A-Za-z0-9.+_-]{1,40}$"), "platform", Pattern.compile("^(ios|android)$"),
            "updateId", Pattern.compile("^[A-Za-z0-9-]{1,64}$"), "runtimeVersion", Pattern.compile("^[A-Za-z0-9.+_-]{1,40}$"), "channel", Pattern.compile("^[a-z0-9_.-]{1,40}$"),
            "messageKey", Pattern.compile("^[a-z][a-z0-9_.]{0,79}$"), "screen", Pattern.compile("^[a-z0-9_./-]{1,80}$"), "conversationId", Pattern.compile("^[A-Za-z0-9_:-]{1,120}$"));
    private static final Duration CLOCK_SKEW = Duration.ofDays(7);

    public record Saved(String id, String eventType, Instant receivedAt, boolean replay) {}

    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final RateLimiter limiter;
    private AuditRecorder audit = AuditRecorder.NONE;

    public ClientTelemetryService(TenantScopedTransactions tx, JdbcTemplate jdbc, Clock clock, RateLimiter limiter) { this.tx = tx; this.jdbc = jdbc; this.clock = clock; this.limiter = limiter; }

    public ClientTelemetryService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a); return this; }

    public void authorize(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }

    /** {@code body}: field name -> string value (the controller rejects non-string values); validated here against the per-type schema. */
    public Saved record(TenantContext ctx, Map<String, String> body, String idempotencyKey) {
        authorize(ctx);
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 200) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        limiter.acquireOrThrow(IdempotencyKeys.sha256(ctx.tenantId() + "|" + ctx.actorId()));
        if (body == null) throw new Failure(Kind.INVALID, "request body is required");
        String type = body.get("eventType");
        Set<String> extra = type == null ? null : FIELDS.get(type);
        if (extra == null) throw new Failure(Kind.INVALID, "eventType must be one of push_opened, ota_applied, app_version, screenshot_detected");
        for (String k : body.keySet()) if (!COMMON.contains(k) && !extra.contains(k)) throw new Failure(Kind.INVALID, "field " + k + " is not allowed for " + type);
        for (var e : body.entrySet()) {
            Pattern p = PATTERNS.get(e.getKey());
            if (p != null && e.getValue() != null && !p.matcher(e.getValue()).matches()) throw new Failure(Kind.INVALID, e.getKey() + " has an invalid format");
        }
        String device = body.get("deviceId"), app = body.get("appVersion");
        if (device == null) throw new Failure(Kind.INVALID, "deviceId is required");
        if (app == null) throw new Failure(Kind.INVALID, "appVersion is required");
        if ("ota_applied".equals(type)) for (String f : List.of("updateId", "runtimeVersion", "channel")) if (body.get(f) == null) throw new Failure(Kind.INVALID, f + " is required for ota_applied");
        if ("screenshot_detected".equals(type) && body.get("screen") == null) throw new Failure(Kind.INVALID, "screen is required for screenshot_detected");
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        Instant clientTime = null;
        if (body.get("clientTime") != null) {
            try { clientTime = Instant.parse(body.get("clientTime")).truncatedTo(ChronoUnit.MICROS); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "clientTime must be an ISO-8601 instant"); }
            if (clientTime.isBefore(now.minus(CLOCK_SKEW)) || clientTime.isAfter(now.plus(CLOCK_SKEW))) throw new Failure(Kind.INVALID, "clientTime is out of range");
        }
        final Instant ct = clientTime;
        return tx.execute(ctx, () -> {
            var prior = jdbc.query("select id::text, event_type, received_at from platform.client_telemetry where tenant_id = ? and actor_id = ? and idempotency_key = ?",
                    (rs, i) -> new Saved(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant(), true), ctx.tenantId(), ctx.actorId(), idempotencyKey);
            if (!prior.isEmpty()) {
                if (!prior.get(0).eventType().equals(type)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return prior.get(0);
            }
            Integer own = jdbc.queryForObject("select count(*) from platform.push_device where tenant_id = ? and actor_id = ? and device_id = ?", Integer.class, ctx.tenantId(), ctx.actorId(), device);
            if (own == null || own == 0) throw new Failure(Kind.NOT_FOUND, "device not registered to you");
            String id = UUID.randomUUID().toString();
            jdbc.update("insert into platform.client_telemetry (tenant_id, id, actor_id, device_id, event_type, app_version, platform, update_id, runtime_version, channel, message_key, screen, "
                    + "conversation_id, client_time, received_at, idempotency_key) values (?,?::uuid,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", ctx.tenantId(), id, ctx.actorId(), device, type, app,
                    body.get("platform"), body.get("updateId"), body.get("runtimeVersion"), body.get("channel"), body.get("messageKey"), body.get("screen"), body.get("conversationId"),
                    ct == null ? null : Timestamp.from(ct), Timestamp.from(now), idempotencyKey);
            if ("screenshot_detected".equals(type)) {
                String conv = body.get("conversationId");
                String after = "{\"telemetryId\":\"" + id + "\",\"screen\":\"" + body.get("screen") + "\"" + (conv == null ? "" : ",\"conversationId\":\"" + conv + "\"") + ",\"source\":\"client\"}";
                audit.record(ctx, null, "CHAT_SCREENSHOT_DETECTED", conv != null ? conv : body.get("screen"), "Screenshot detected by the app (client-reported) on " + body.get("screen"),
                        new AuditRecorder.Structured(null, after, null, device, app, ct, false));
            }
            return new Saved(id, type, now, false);
        });
    }
}
