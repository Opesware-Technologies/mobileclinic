package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.handoff.HandoffRepository.Link;
import com.opeshealth.platform.application.handoff.HandoffRepository.Pairing;
import com.opeshealth.platform.application.handoff.HandoffRepository.Transfer;
import com.opeshealth.platform.application.handoff.HandoffService;
import com.opeshealth.platform.domain.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * "Continue on another device": pairing a signed-in PC with the same user's signed-in phone (QR or typed code + number matching), the caller's device links,
 * and resource transfers between the two. Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation.
 * Pairing never creates a session: every call needs the caller's own valid token, and every check binds to the token's actor, tenant and facilities.
 * Responses carrying a code are never cached.
 */
@RestController
@RequestMapping("/api/v1/platform/handoff")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class HandoffController {
    public static final String FLAG = "api.mobile_practitioner";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record PcView(String browser, String os, String label, String ip, String requestedAt) {}
    public record PairingCreatedView(String pairingId, String code, String qrPayload, int matchNumber, String expiresAt, PcView pc) {}
    public record PairingView(String pairingId, String status, String expiresAt, String phoneLabel, String linkId, long version) {}
    public record ClaimView(String pairingId, String expiresAt, PcView pc, List<Integer> choices) {}
    public record LinkView(String linkId, String pcLabel, String pcBrowser, String pcOs, String phoneLabel, String createdAt, String expiresAt, String revokedAt, boolean currentSession,
                           long version) {}
    public record LinkList(List<LinkView> items) {}
    public record RevokedAll(int revoked) {}
    public record ResourceView(String type, String id, long version) {}
    public record TransferView(String transferId, String linkId, String target, ResourceView resource, String step, String facilityId, String createdAt, String expiresAt,
                               String acceptedAt, long version) {}
    public record TransferList(List<TransferView> items) {}

    private final HandoffService service;
    private final TenantFeatureFlags flags;
    private final int trustedProxyHops;

    public HandoffController(HandoffService service, TenantFeatureFlags flags, @Value("${opes.security.auth-rate-limit.trusted-proxy-hops:0}") int trustedProxyHops) {
        this.service = service; this.flags = flags; this.trustedProxyHops = Math.max(0, trustedProxyHops);
    }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        service.authorize(ctx);
        return ctx;
    }

    // ---- pairing ----------------------------------------------------------------------------------------------------------------
    @PostMapping("/pairings")
    public ResponseEntity<PairingCreatedView> createPairing(HttpServletRequest req) {
        TenantContext ctx = gate();
        var c = service.createPairing(ctx, new HandoffService.PcInfo(req.getHeader("User-Agent"), clientAddress(req), sessionId()));
        Pairing p = c.pairing();
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(new PairingCreatedView(p.id(), c.code(), c.qrPayload(), c.matchNumber(), s(p.expiresAt()), pc(p)));
    }

    @GetMapping("/pairings/{id}")
    public ResponseEntity<PairingView> pairing(@PathVariable String id) {
        TenantContext ctx = gate();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(view(service.pairing(ctx, id, sessionId())));
    }

    @PostMapping("/pairings/claim")
    public ResponseEntity<ClaimView> claim(@RequestBody(required = false) String body, HttpServletRequest req) {
        TenantContext ctx = gate();
        JsonNode b = object(body);
        var c = service.claim(ctx, str(b, "code"), str(b, "deviceLabel"), clientAddress(req));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new ClaimView(c.pairing().id(), s(c.pairing().expiresAt()), pc(c.pairing()), c.choices()));
    }

    @PostMapping("/pairings/{id}/approve")
    public LinkView approve(@PathVariable String id, @RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        JsonNode n = object(body).get("number");
        if (n == null || !n.isIntegralNumber()) throw new Failure(Kind.INVALID, "number must be an integer");
        return view(service.approve(ctx, id, n.asInt()), null);
    }

    @PostMapping("/pairings/{id}/deny")
    public PairingView deny(@PathVariable String id) { return view(service.deny(gate(), id)); }

    // ---- links ------------------------------------------------------------------------------------------------------------------
    @GetMapping("/links")
    public LinkList links() {
        TenantContext ctx = gate();
        String sid = sessionId();
        return new LinkList(service.links(ctx).stream().map(l -> view(l, sid)).toList());
    }

    @PostMapping("/links/{id}/revocation")
    public LinkView revoke(@PathVariable String id) { return view(service.revoke(gate(), id), null); }

    @PostMapping("/links/revocation-all")
    public RevokedAll revokeAll() { return new RevokedAll(service.revokeAll(gate())); }

    // ---- transfers --------------------------------------------------------------------------------------------------------------
    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    public TransferView send(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        JsonNode b = object(body);
        JsonNode r = b.get("resource");
        if (r == null || !r.isObject()) throw new Failure(Kind.INVALID, "resource must be an object {type, id, version}");
        JsonNode v = r.get("version");
        if (v != null && !v.isNull() && !v.isIntegralNumber()) throw new Failure(Kind.INVALID, "resource.version must be an integer");
        return view(service.send(ctx, new HandoffService.TransferInput(str(b, "linkId"), str(b, "target"), str(r, "type"), str(r, "id"), v == null || v.isNull() ? null : v.asLong(),
                str(b, "step")), key));
    }

    @GetMapping("/transfers/pending")
    public TransferList pending(@RequestParam(required = false) String target) {
        TenantContext ctx = gate();
        return new TransferList(service.pending(ctx, target, sessionId()).stream().map(HandoffController::view).toList());
    }

    @PostMapping("/transfers/{id}/acceptance")
    public TransferView accept(@PathVariable String id) { return view(service.accept(gate(), id)); }

    // ---- helpers ----------------------------------------------------------------------------------------------------------------
    /** The OIDC session id ("sid") of the caller's token, when the identity provider sets one: binds a pairing / pending poll to one browser session. */
    static String sessionId() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof Jwt j) {
            Object sid = j.getClaims().get("sid");
            if (sid instanceof String s && !s.isBlank() && s.length() <= 128) return s;
        }
        return null;
    }

    private String clientAddress(HttpServletRequest req) {
        String peer = req.getRemoteAddr() == null ? "unknown" : req.getRemoteAddr();
        if (trustedProxyHops == 0) return peer;
        String xff = req.getHeader("X-Forwarded-For");
        if (xff == null || xff.isBlank()) return peer;
        String[] parts = xff.split(",");
        String v = parts[Math.max(0, parts.length - trustedProxyHops)].trim();
        return v.isEmpty() || v.length() > 64 ? peer : v;
    }

    private static JsonNode object(String raw) {
        if (raw == null || raw.isBlank()) throw new Failure(Kind.INVALID, "body is required");
        JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject()) throw new Failure(Kind.INVALID, "request body must be a JSON object");
        return b;
    }

    private static String str(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new Failure(Kind.INVALID, f + " must be a string");
        return n.asString();
    }

    private static String s(Instant i) { return i == null ? null : i.toString(); }

    private static PcView pc(Pairing p) {
        return new PcView(p.pcBrowser(), p.pcOs(), p.pcBrowser() + " · " + p.pcOs(), p.pcIp(), s(p.createdAt()));
    }

    private PairingView view(Pairing p) { return new PairingView(p.id(), service.statusAt(p), s(p.expiresAt()), p.phoneLabel(), p.linkId(), p.version()); }

    private static LinkView view(Link l, String sid) {
        return new LinkView(l.id(), HandoffService.pcLabel(l), l.pcBrowser(), l.pcOs(), l.phoneLabel(), s(l.createdAt()), s(l.expiresAt()), s(l.revokedAt()),
                sid != null && sid.equals(l.pcSessionId()), l.version());
    }

    private static TransferView view(Transfer t) {
        return new TransferView(t.id(), t.linkId(), t.target(), new ResourceView(t.resourceType(), t.resourceId(), t.resourceVersion()), t.step(), t.facilityId(), s(t.createdAt()),
                s(t.expiresAt()), s(t.acceptedAt()), t.version());
    }
}
