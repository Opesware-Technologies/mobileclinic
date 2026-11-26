package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.push.StaffNotificationService;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** The caller's own staff notification feed. Flag api.mobile_practitioner (default OFF => 404). Role check before header/query validation. */
@RestController
@RequestMapping("/api/v1/platform/my-notifications")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MyNotificationsController {
    public static final String FLAG = "api.mobile_practitioner";

    public record EntryView(String id, String facilityId, String category, String messageKey, String refType, String refId, String createdAt, String readAt, long version, String severity) {}
    public record FeedPage(List<EntryView> items, String nextCursor, long unread) {}

    private final StaffNotificationService service;
    private final TenantFeatureFlags flags;

    public MyNotificationsController(StaffNotificationService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static EntryView view(StaffNotificationService.Entry e) {
        return new EntryView(e.id(), e.facilityId(), e.category(), e.messageKey(), e.refType(), e.refId(), e.createdAt().toString(), e.readAt() == null ? null : e.readAt().toString(), e.version(),
                com.opeshealth.platform.application.push.PushNotificationSender.severity(e.messageKey()).db());
    }

    @GetMapping
    public FeedPage mine(@RequestParam(required = false) String unread, @RequestParam(required = false) String cursor, @RequestParam(required = false) String limit) {
        TenantContext ctx = gate();
        service.authorize(ctx);
        int l = 50;
        if (limit != null) { try { l = Integer.parseInt(limit.trim()); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "invalid limit"); } }
        if (unread != null && !unread.equals("true") && !unread.equals("false")) throw new Failure(Kind.INVALID, "unread must be true or false");
        var p = service.mine(ctx, "true".equals(unread), cursor, l);
        return new FeedPage(p.items().stream().map(MyNotificationsController::view).toList(), p.nextCursor(), p.unread());
    }

    @PostMapping("/{id}/read")
    public EntryView read(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = gate();
        service.authorize(ctx);
        Long v = null;
        if (ifMatch != null && !ifMatch.isBlank()) {
            try { v = Long.parseLong(ifMatch.replace("W/", "").replace("\"", "").trim()); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "invalid If-Match"); }
        }
        return view(service.markRead(ctx, id, v));
    }
}
