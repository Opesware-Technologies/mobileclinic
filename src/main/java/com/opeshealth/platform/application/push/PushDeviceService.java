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
 * A device id / push token is bound to one user per tenant: registering moves it (other users' rows are removed, unique indexes enforce it).
 * PUT is an upsert keyed by the device id (naturally idempotent); If-Match is optional and, when sent, must equal the current version (412 otherwise).
 */
public class PushDeviceService {
    public static final Set<String> ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "lab_technician", "cashier", "radiographer");   // + cashier, radiographer: shift notifications reach every mobile staff role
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
            // S-10: shared ward phone - the token / device now belongs to this user only; the previous user stops receiving alerts here
            int moved = repo.releaseFromOtherActors(ctx.tenantId(), ctx.actorId(), deviceId, in.pushToken());
            if (moved > 0) audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "push-device:" + deviceId, "Push notification device moved from previous user (" + moved + " registration(s) removed)");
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

    /** Masks a token for display: the app only needs to recognise its own registration. */
    public static String mask(String token) {
        int open = token.indexOf('[');
        String inner = token.substring(open + 1, token.length() - 1);
        return token.substring(0, open + 1) + "…" + inner.substring(Math.max(0, inner.length() - 4)) + "]";
    }

    // ---- tenant push alerting setting (admin) -----------------------------------------------------------------------------------------
    public static final Set<String> SETTING_ROLES = Set.of("admin");
    public record AlertSettingView(String status, PushDeviceRepository.AlertSetting setting) {}

    public void authorizeSetting(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(SETTING_ROLES::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }

    public AlertSettingView alertSetting(TenantContext ctx) {
        authorizeSetting(ctx);
        return tx.execute(ctx, () -> repo.alertSetting(ctx.tenantId()).map(s -> new AlertSettingView("configured", s)).orElse(new AlertSettingView("not_configured", null)));
    }

    /**
     * Create (no If-Match / If-Match 0) or replace (If-Match = current version). iosCriticalAlerts lets EMERGENCY pushes break through iOS Focus / silent mode, and only
     * when the build also carries Apple's critical-alerts entitlement (server configuration opes.push.ios-critical-entitlement). Audited; outbox event (no PHI).
     */
    public AlertSettingView putAlertSetting(TenantContext ctx, Boolean iosCriticalAlerts, Long ifMatch) {
        authorizeSetting(ctx);
        if (iosCriticalAlerts == null) throw new Failure(Kind.INVALID, "iosCriticalAlerts is required");
        return tx.execute(ctx, () -> {
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            var cur = repo.alertSetting(ctx.tenantId());
            var s = new PushDeviceRepository.AlertSetting(iosCriticalAlerts, ctx.actorId(), now, 1);
            if (cur.isEmpty()) {
                if (ifMatch != null && ifMatch != 0) throw new Failure(Kind.VERSION_CONFLICT, "no setting exists yet (If-Match 0 or none to create)");
                repo.insertAlertSetting(ctx.tenantId(), s);
            } else {
                if (ifMatch == null) throw new Failure(Kind.INVALID, "If-Match header (current version) is required to change the setting");
                if (ifMatch != cur.get().version() || !repo.updateAlertSetting(ctx.tenantId(), s, ifMatch))
                    throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.get().version());
            }
            events.publish(ctx, ctx.tenantId(), "platform.push_alert_setting.changed", "{\"iosCriticalAlerts\":" + iosCriticalAlerts + "}");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "push-alert-setting", "Push alert setting changed (iOS critical alerts " + (iosCriticalAlerts ? "on" : "off") + ")");
            return new AlertSettingView("configured", repo.alertSetting(ctx.tenantId()).orElseThrow());
        });
    }
}
