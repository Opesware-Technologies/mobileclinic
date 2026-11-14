package com.opeshealth.platform.api;

import com.opeshealth.platform.application.ApiKeyAdminService;
import com.opeshealth.platform.application.ApiKeyException;
import com.opeshealth.platform.application.ApiKeyException.Kind;
import com.opeshealth.platform.application.ApiKeyGateway;
import com.opeshealth.platform.application.ApiKeyModels.*;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.ApiProducts.Access;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Tenant-admin API for partner clients and keys, reachable only with the admin's own login (a key can never reach /platform/**).
 * Platform property opes.api-keys.enabled (default OFF: this controller does not exist) AND tenant flag api.keys (default OFF => 404).
 * The full key appears once, in the response that creates it; no later call can return it.
 */
@RestController
@RequestMapping("/api/v1/platform")
@ConditionalOnProperty(name = "opes.api-keys.enabled", havingValue = "true")
public class ApiKeysController {
    public record ClientRequest(String name, List<String> facilityIds, Integer rateLimitPerMinute) {}
    public record ClientView(String id, String name, String status, List<String> facilityIds, Integer rateLimitPerMinute, Instant createdAt, Instant revokedAt) {}
    public record ClientPage(List<ClientView> items, String nextCursor) {}
    public record ScopeGrant(String product, String access) {}
    public record KeyRequest(List<ScopeGrant> scopes, Integer ttlDays) {}
    public record RotateRequest(Integer overlapDays, Integer ttlDays) {}
    public record KeyView(String id, String clientId, String prefix, List<ScopeGrant> scopes, String status, Instant createdAt, Instant expiresAt, Instant revokedAt, String rotatedTo) {}
    public record KeyPage(List<KeyView> items, String nextCursor) {}
    public record IssuedKeyView(KeyView key, String apiKey) {
        @Override public String toString() { return "IssuedKeyView[redacted]"; }
    }

    private final ApiKeyAdminService service;
    private final TenantFeatureFlags flags;
    private final java.time.Clock clock;

    public ApiKeysController(ApiKeyAdminService service, TenantFeatureFlags flags, java.time.Clock clock) {
        this.service = service;
        this.flags = flags;
        this.clock = clock;
    }

    static TenantContext gate(TenantFeatureFlags flags) {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, ApiKeyGateway.FLAG)) throw new ApiKeyException(Kind.NOT_FOUND, "API keys are not enabled for this tenant");
        return ctx;
    }

    static int bounded(int limit) { return Math.max(1, Math.min(limit, 200)); }

    private static ClientView view(Client c) {
        return new ClientView(c.clientId(), c.name(), c.status(), c.facilityIds().stream().sorted().toList(), c.rateLimitPerMinute(), c.createdAt(), c.revokedAt());
    }

    private KeyView view(com.opeshealth.platform.application.ApiKeyModels.KeyView k) {
        var r = k.row();
        return new KeyView(r.keyId(), r.clientId(), r.prefix(), k.scopes().entrySet().stream().map(e -> new ScopeGrant(e.getKey(), e.getValue().db())).toList(),
                r.status(clock.instant()), r.createdAt(), r.expiresAt(), r.revokedAt(), r.rotatedTo());
    }

    private static Map<String, Access> scopes(List<ScopeGrant> in) {
        if (in == null) return Map.of();
        Map<String, Access> out = new LinkedHashMap<>();
        for (ScopeGrant g : in) {
            if (g == null || g.product() == null || g.access() == null) throw new ApiKeyException(Kind.INVALID, "each scope needs product and access (read|write)");
            Access a;
            try { a = Access.fromDb(g.access()); } catch (IllegalArgumentException e) { throw new ApiKeyException(Kind.INVALID, "access must be read or write"); }
            if (out.put(g.product(), a) != null) throw new ApiKeyException(Kind.INVALID, "duplicate product scope");
        }
        return out;
    }

    @PostMapping("/api-clients")
    @ResponseStatus(HttpStatus.CREATED)
    public ClientView createClient(@RequestBody ClientRequest in) {
        var ctx = gate(flags);
        return view(service.createClient(ctx, in.name(), in.facilityIds() == null ? Set.of() : Set.copyOf(in.facilityIds()), in.rateLimitPerMinute()));
    }

    @GetMapping("/api-clients")
    public ClientPage listClients(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate(flags);
        int n = bounded(limit);
        var rows = service.clients(ctx, cursor, n + 1);
        boolean more = rows.size() > n;
        var page = more ? rows.subList(0, n) : rows;
        return new ClientPage(page.stream().map(ApiKeysController::view).toList(), more ? page.get(page.size() - 1).clientId() : null);
    }

    @PostMapping("/api-clients/{id}/revoke")
    public ClientView revokeClient(@PathVariable String id) { return view(service.revokeClient(gate(flags), id)); }

    @PostMapping("/api-clients/{id}/keys")
    @ResponseStatus(HttpStatus.CREATED)
    public IssuedKeyView issue(@PathVariable String id, @RequestBody KeyRequest in) {
        var ctx = gate(flags);
        IssuedKey k = service.issueKey(ctx, id, scopes(in.scopes()), in.ttlDays());
        return new IssuedKeyView(view(k.key()), k.apiKey());
    }

    @GetMapping("/api-clients/{id}/keys")
    public KeyPage listKeys(@PathVariable String id, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate(flags);
        int n = bounded(limit);
        var rows = service.keys(ctx, id, cursor, n + 1);
        boolean more = rows.size() > n;
        var page = more ? rows.subList(0, n) : rows;
        return new KeyPage(page.stream().map(this::view).toList(), more ? page.get(page.size() - 1).row().keyId() : null);
    }

    @PostMapping("/api-keys/{id}/revoke")
    public KeyView revokeKey(@PathVariable String id) { return view(service.revokeKey(gate(flags), id)); }

    @PostMapping("/api-keys/{id}/rotate")
    @ResponseStatus(HttpStatus.CREATED)
    public IssuedKeyView rotate(@PathVariable String id, @RequestBody(required = false) RotateRequest in) {
        var ctx = gate(flags);
        IssuedKey k = service.rotateKey(ctx, id, in == null ? null : in.overlapDays(), in == null ? null : in.ttlDays());
        return new IssuedKeyView(view(k.key()), k.apiKey());
    }
}
