package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.push.PushDeviceService;
import com.opeshealth.platform.application.push.PushNotificationSender;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tenant push alerting setting (admin) and the alerting standard's channel list. Flag api.mobile_practitioner (default OFF => 404). Role check before headers/body.
 * The channel list is the contract the mobile app registers its Android channels from (ids, severity, importance, sound); it carries no tenant data.
 */
@RestController
@RequestMapping("/api/v1/platform/push-alert-settings")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PushAlertSettingsController {
    public static final String FLAG = "api.mobile_practitioner";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record ChannelView(String id, String severity, String importance, String sound, boolean bypassDnd, String nameEn, String nameFr) {}
    public record SettingView(String status, Boolean iosCriticalAlerts, String updatedBy, String updatedAt, Long version, List<ChannelView> androidChannels) {}

    private final PushDeviceService service;
    private final TenantFeatureFlags flags;

    public PushAlertSettingsController(PushDeviceService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static SettingView view(PushDeviceService.AlertSettingView v) {
        var ch = PushNotificationSender.ANDROID_CHANNELS.stream().map(c -> new ChannelView(c.id(), c.severity().db(), c.importance(), c.sound(), c.bypassDnd(), c.nameEn(), c.nameFr())).toList();
        var s = v.setting();
        return s == null ? new SettingView(v.status(), false, null, null, null, ch)
                : new SettingView(v.status(), s.iosCriticalAlerts(), s.updatedBy(), s.updatedAt().toString(), s.version(), ch);
    }

    @GetMapping
    public SettingView get() {
        TenantContext ctx = gate();
        service.authorizeSetting(ctx);
        return view(service.alertSetting(ctx));
    }

    @PutMapping
    public SettingView put(@RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String raw) {
        TenantContext ctx = gate();
        service.authorizeSetting(ctx);
        Long v = null;
        if (ifMatch != null && !ifMatch.isBlank()) {
            try { v = Long.parseLong(ifMatch.replace("W/", "").replace("\"", "").trim()); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "invalid If-Match"); }
        }
        if (raw == null || raw.isBlank()) throw new Failure(Kind.INVALID, "request body is required");
        JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject()) throw new Failure(Kind.INVALID, "request body must be a JSON object");
        JsonNode n = b.get("iosCriticalAlerts");
        if (n != null && !n.isNull() && !n.isBoolean()) throw new Failure(Kind.INVALID, "iosCriticalAlerts must be a boolean");
        return view(service.putAlertSetting(ctx, n == null || n.isNull() ? null : n.asBoolean(), v));
    }
}
