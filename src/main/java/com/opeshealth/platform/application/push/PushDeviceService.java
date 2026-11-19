package com.opeshealth.platform.application.push;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.push.PushDeviceRepository.Device;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Mobile practitioner app: Expo push-token registration per (user, device). Flag api.mobile_practitioner (checked by the controller). A user only ever sees,
 * replaces or removes their OWN registrations (actor from the verified token, never from the request). Roles (placeholders, D37): the practitioner app roles.
 * PUT is an upsert keyed by the device id (naturally idempotent); If-Match is optional and, when sent, must equal the current version (412 otherwise).
 */
public class PushDeviceService {
    public static final Set<String> ROLES = Set.of("admin", "clinician", "triage_nurse", "pharmacist", "lab_technician");
    static final Pattern DEVICE_ID = Pattern.compile("^[A-Za-z0-9._:-]{1,128}$");
    static final Pattern TOKEN = Pattern.compile("^Expo(nent)?PushToken\\[[A-Za-z0-9_-]{10,200}\\]$");
    static final Set<String> PLATFORMS = Set.of("ios", "android");

    public record Registration(String platform, String pushToken, String appVersion) {}
    public record Saved(Device device, boolean created) {}

    /** Outbox port (ids only). */
    public interface Events { void publish(TenantContext ctx, String aggregateId, String eventType, String payloadJson); }

    private final TenantScopedTransactions tx;
    private final PushDeviceRepository repo;
    private final Events events;
    private final AuditRecorder audit;
    private final PushNotificationSender sender;
    private final Clock clock;

    public PushDeviceService(TenantScopedTransactions tx, PushDeviceRepository repo, Events events, AuditRecorder audit, PushNotificationSender sender, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.audit = audit == null ? AuditRecorder.NONE : audit; this.sender = sender; this.clock = clock;
    }

    public void authorize(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }

    public Saved register(TenantContext ctx, String deviceId, Registration in, Long ifMatch) {
        authorize(ctx);
        if (deviceId == null || !DEVICE_ID.matcher(deviceId).matches()) throw new Failure(Kind.INVALID, "deviceId must match ^[A-Za-z0-9._:-]{1,128}$");
        if (in == null) throw new Failure(Kind.INVALID, "body is required");
        if (in.platform() == null || !PLATFORMS.contains(in.platform())) throw new Failure(Kind.INVALID, "platform must be ios or android");
        if (in.pushToken() == null || !TOKEN.matcher(in.pushToken()).matches()) throw new Failure(Kind.INVALID, "pushToken must be an Expo push token");
        if (in.appVersion() != null && (in.appVersion().length() > 40 || in.appVersion().isBlank())) throw new Failure(Kind.INVALID, "appVersion must be 1-40 characters");
        return tx.execute(ctx, () -> {
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            var cur = repo.find(ctx.tenantId(), ctx.actorId(), deviceId);
            Saved out;
            if (cur.isEmpty()) {
                if (ifMatch != null) throw new Failure(Kind.VERSION_CONFLICT, "If-Match sent but this device is not registered");
                Device d = new Device(ctx.actorId(), deviceId, in.platform(), in.pushToken(), in.appVersion(), now, now, 1);
                repo.insert(ctx.tenantId(), d);
                out = new Saved(d, true);
            } else {
                Device c = cur.get();
                if (ifMatch != null && ifMatch != c.version()) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + c.version());
                Device d = new Device(c.actorId(), deviceId, in.platform(), in.pushToken(), in.appVersion(), c.registeredAt(), now, c.version() + 1);
                if (!repo.update(ctx.tenantId(), d, c.version())) throw new Failure(Kind.VERSION_CONFLICT, "device changed concurrently");
                out = new Saved(d, false);
            }
            events.publish(ctx, deviceId, "platform.push_device.registered", "{\"deviceId\":\"" + deviceId + "\",\"platform\":\"" + in.platform() + "\",\"version\":" + out.device().version() + "}");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "push-device:" + deviceId, "Push notification device " + (out.created() ? "registered" : "updated") + " (" + in.platform() + ")");
            return out;
        });
    }

    public List<Device> mine(TenantContext ctx) {
        authorize(ctx);
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(), ctx.actorId()));
    }

    public void remove(TenantContext ctx, String deviceId) {
        authorize(ctx);
        if (deviceId == null || !DEVICE_ID.matcher(deviceId).matches()) throw new Failure(Kind.NOT_FOUND, "device not registered");
        tx.execute(ctx, () -> {
            if (!repo.delete(ctx.tenantId(), ctx.actorId(), deviceId)) throw new Failure(Kind.NOT_FOUND, "device not registered");
            events.publish(ctx, deviceId, "platform.push_device.removed", "{\"deviceId\":\"" + deviceId + "\"}");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "push-device:" + deviceId, "Push notification device removed");
            return null;
        });
    }

    /** Internal (no endpoint): send a generic, PHI-free message key to every device of {@code actorId} in the caller's tenant. */
    public PushNotificationSender.Result notifyActor(TenantContext ctx, String actorId, String messageKey) {
        if (messageKey == null || !messageKey.matches("^[a-z][a-z0-9_.]{0,79}$")) throw new Failure(Kind.INVALID, "messageKey must be a generic key");
        List<String> tokens = tx.execute(ctx, () -> repo.list(ctx.tenantId(), actorId).stream().map(Device::pushToken).toList());
        if (tokens.isEmpty()) return PushNotificationSender.Result.NOT_CONFIGURED;
        return sender.send(ctx.tenantId(), tokens, messageKey);
    }

    /** Masks a token for display: the app only needs to recognise its own registration. */
    public static String mask(String token) {
        int open = token.indexOf('[');
        String inner = token.substring(open + 1, token.length() - 1);
        return token.substring(0, open + 1) + "…" + inner.substring(Math.max(0, inner.length() - 4)) + "]";
    }
}
