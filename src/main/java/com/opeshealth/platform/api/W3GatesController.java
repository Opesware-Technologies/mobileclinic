package com.opeshealth.platform.api;

import com.opeshealth.platform.application.W3GateService;
import com.opeshealth.platform.application.W3GateService.GateException;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.W3Gate;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/**
 * Per-tenant record-control gates (W3; Q-C11 to Q-C14), all default OFF. Reads show the UI which rules are enabled; a change needs
 * platform_admin or a clinic admin plus a sign-off reference and a policy version, and is audited.
 */
@RestController
@RequestMapping("/api/v1/platform/w3-gates")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class W3GatesController {
    public record GateView(String gate, String rule, boolean enabled, String signoffReference, String policyVersion, String changedBy, Instant changedAt, long version) {}
    public record GatesView(List<GateView> gates) {}
    public record GateChangeRequest(String gate, Boolean enabled, String signoffReference, String policyVersion) {}
    public record ChangeView(String id, String gate, boolean fromEnabled, boolean toEnabled, String signoffReference, String policyVersion, String changedBy, Instant changedAt) {}
    public record ChangePage(List<ChangeView> items, String nextCursor) {}

    private final W3GateService service;

    public W3GatesController(W3GateService service) { this.service = service; }

    @GetMapping
    public GatesView list() { return new GatesView(service.list(TenantContextHolder.require()).stream().map(W3GatesController::view).toList()); }

    @GetMapping("/history")
    public ChangePage history(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.history(TenantContextHolder.require(), cursor, limit);
        return new ChangePage(page.items().stream().map(c -> new ChangeView(c.id(), c.gate().key(), c.fromEnabled(), c.toEnabled(), c.signoffReference(), c.policyVersion(), c.changedBy(), c.changedAt())).toList(), page.nextCursor());
    }

    @PutMapping
    public GateView set(@RequestHeader("If-Match") long ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                        @RequestBody GateChangeRequest in) {
        var ctx = TenantContextHolder.require();
        // the role is checked inside the service before anything in the body or path is judged; an unknown gate name is reported only after that
        W3Gate g = in.gate() == null ? null : W3Gate.fromKey(in.gate()).orElse(null);
        return view(service.set(ctx, g, in.enabled(), in.signoffReference(), in.policyVersion(), ifMatch, key));
    }

    private static GateView view(W3GateService.State s) {
        return new GateView(s.gate().key(), s.gate().rule(), s.enabled(), s.signoffReference(), s.policyVersion(), s.changedBy(), s.changedAt(), s.version());
    }
}
