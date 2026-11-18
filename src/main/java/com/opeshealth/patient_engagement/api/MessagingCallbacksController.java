package com.opeshealth.patient_engagement.api;

import com.opeshealth.patient_engagement.application.DeliveryReceiptService;
import com.opeshealth.patient_engagement.infrastructure.providers.AfricasTalkingSmsProvider;
import com.opeshealth.patient_engagement.infrastructure.providers.WhatsAppCloudProvider;
import com.opeshealth.platform.application.SecretResolver;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.application.WebhookSignatures;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Public receiver for messaging delivery receipts. Unauthenticated by design; authenticity is verified before anything is read:
 * WhatsApp Cloud API: {@code X-Hub-Signature-256} = sha256 HMAC of the raw body with the Meta app secret (secret reference), plus the {@code hub.verify_token} GET handshake;
 * SMS gateway (Africa's Talking-style, which signs nothing): URL capability token {@code ?sig=} = HMAC(secret, "sms:" + tenantId). Receipts are de-duplicated by event key and can only
 * move a dispatch 'sent' -> 'delivered' | 'failed'. Per-tenant flag {@code api.provider_adapters} (default OFF => 404). Messages and numbers are never logged.
 */
@RestController
@RequestMapping("/api/v1/provider-callbacks/messaging")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MessagingCallbacksController {
    static final String FLAG = "api.provider_adapters";

    private final DeliveryReceiptService receipts;
    private final TenantFeatureFlags flags;
    private final SecretResolver secrets;
    private final String smsSecretRef, waAppSecretRef, waVerifyTokenRef;

    public MessagingCallbacksController(DeliveryReceiptService receipts, TenantFeatureFlags flags, SecretResolver secrets,
            @Value("${opes.messaging.sms.webhook-secret-ref:OPES_SMS_WEBHOOK_SECRET}") String smsSecretRef, @Value("${opes.messaging.whatsapp.app-secret-ref:OPES_WHATSAPP_APP_SECRET}") String waAppSecretRef,
            @Value("${opes.messaging.whatsapp.verify-token-ref:OPES_WHATSAPP_VERIFY_TOKEN}") String waVerifyTokenRef) {
        this.receipts = receipts; this.flags = flags; this.secrets = secrets; this.smsSecretRef = smsSecretRef; this.waAppSecretRef = waAppSecretRef; this.waVerifyTokenRef = waVerifyTokenRef;
    }

    static final java.util.regex.Pattern TENANT = java.util.regex.Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private static TenantContext system(String tenantId) { return new TenantContext(tenantId, Set.of(TenantContext.ALL_FACILITIES), "system:message-provider", Set.of("system"), false); }

    @PostMapping(path = "/sms/{tenantId}", consumes = MediaType.ALL_VALUE)
    public ResponseEntity<?> sms(@PathVariable String tenantId, @RequestParam(required = false) String sig, @RequestBody(required = false) String body) {
        if (tenantId == null || !TENANT.matcher(tenantId).matches()) return unauthorized();
        String secret = secret(smsSecretRef);
        if (secret == null) return problem(HttpStatus.SERVICE_UNAVAILABLE, "webhook secret is not configured");
        if (sig == null || !WebhookSignatures.verifyUrlToken(secret, "sms:" + tenantId, sig)) return unauthorized();
        if (!flags.isEnabled(system(tenantId), FLAG)) return problem(HttpStatus.NOT_FOUND, "not found");
        return apply(tenantId, "sms", AfricasTalkingSmsProvider.parseReport(body == null ? "" : body));
    }

    @GetMapping("/whatsapp/{tenantId}")   // Meta webhook verification handshake
    public ResponseEntity<?> whatsappVerify(@PathVariable String tenantId, @RequestParam(name = "hub.mode", required = false) String mode, @RequestParam(name = "hub.verify_token", required = false) String token,
            @RequestParam(name = "hub.challenge", required = false) String challenge) {
        String expected = secret(waVerifyTokenRef);
        if (expected == null) return problem(HttpStatus.SERVICE_UNAVAILABLE, "verify token is not configured");
        if (!"subscribe".equals(mode) || token == null || challenge == null || !WebhookSignatures.constantTimeEquals(expected, token)) return problem(HttpStatus.FORBIDDEN, "verification failed");
        if (!challenge.matches("[A-Za-z0-9_-]{1,100}")) return problem(HttpStatus.BAD_REQUEST, "invalid challenge");
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(challenge);
    }

    @PostMapping(path = "/whatsapp/{tenantId}", consumes = MediaType.ALL_VALUE)
    public ResponseEntity<?> whatsapp(@PathVariable String tenantId, @RequestHeader(value = "X-Hub-Signature-256", required = false) String sig, @RequestBody(required = false) byte[] raw) {
        if (tenantId == null || !TENANT.matcher(tenantId).matches()) return unauthorized();
        String secret = secret(waAppSecretRef);
        if (secret == null) return problem(HttpStatus.SERVICE_UNAVAILABLE, "app secret is not configured");
        byte[] body = raw == null ? new byte[0] : raw;
        if (!WebhookSignatures.verifyMetaSha256(secret, sig, body)) return unauthorized();
        if (!flags.isEnabled(system(tenantId), FLAG)) return problem(HttpStatus.NOT_FOUND, "not found");
        try { return apply(tenantId, "whatsapp", WhatsAppCloudProvider.parseStatuses(new String(body, StandardCharsets.UTF_8))); }
        catch (RuntimeException e) { return problem(HttpStatus.BAD_REQUEST, "malformed payload"); }
    }

    private ResponseEntity<?> apply(String tenantId, String channel, java.util.List<com.opeshealth.patient_engagement.application.MessageProvider.Receipt> list) {
        var counts = new EnumMap<DeliveryReceiptService.Result, Integer>(DeliveryReceiptService.Result.class);
        for (var r : list) counts.merge(receipts.apply(system(tenantId), channel, r), 1, Integer::sum);
        return ResponseEntity.ok(Map.of("received", list.size(), "applied", counts.getOrDefault(DeliveryReceiptService.Result.DELIVERED, 0) + counts.getOrDefault(DeliveryReceiptService.Result.FAILED, 0), "duplicates", counts.getOrDefault(DeliveryReceiptService.Result.DUPLICATE, 0)));
    }

    private static ResponseEntity<ProblemDetail> unauthorized() { return problem(HttpStatus.UNAUTHORIZED, "callback authenticity could not be verified"); }

    private String secret(String ref) {
        try { return secrets.resolve(ref); } catch (IllegalStateException e) { return null; }
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus s, String detail) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(s, detail);
        p.setTitle(s.getReasonPhrase());
        return ResponseEntity.status(s).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(p);
    }
}
