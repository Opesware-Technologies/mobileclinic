package com.opeshealth.platform.api;

import com.opeshealth.platform.application.websiteintake.WebsiteIntakeException;
import com.opeshealth.platform.application.websiteintake.WebsiteIntakeException.Kind;
import com.opeshealth.platform.application.websiteintake.WebsiteIntakeService;
import com.opeshealth.platform.application.websiteintake.WebsiteIntakeService.Receipt;
import com.opeshealth.platform.application.websiteintake.WebsiteIntakeService.Submitter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * PUBLIC (unauthenticated; SecurityConfig pins exactly these two POST paths) intake of the public website forms, the shapes the SPA's
 * {@code submitContactInquiry} / {@code submitSignupToSpringBoot} send (src/platform/signup.ts):
 * <ul>
 *   <li>{@code POST /api/v1/public/contact-inquiries}: contact page, cloud SaaS consultation, on-premise proposal and custom-build scoping
 *       ({@code inquiryType});</li>
 *   <li>{@code POST /api/v1/public/signup-requests}: "Register your facility" (never creates a tenant or an account).</li>
 * </ul>
 * Both answer 202 {@code {referenceCode, submittedAt, status: "NEW", message}} once the submission is stored; the sales-inbox e-mail follows out of the
 * request path, and so does the acknowledgement to the submitter (written in {@code language}: "en" / "fr"). Honeypot {@code websiteHoneypot} (or {@code website}). Rate limited (429 + Retry-After). Kept out of the OpenAPI spec like the other
 * public routes.
 */
@RestController
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PublicWebsiteIntakeController {
    public static final String CONTACT = "/api/v1/public/contact-inquiries";
    public static final String SIGNUP = "/api/v1/public/signup-requests";
    static final int MAX_BODY = 32_768;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record Accepted(String referenceCode, String submittedAt, String status, String message) {}

    private final WebsiteIntakeService service;
    private final int trustedProxyHops;

    public PublicWebsiteIntakeController(WebsiteIntakeService service, @Value("${opes.security.auth-rate-limit.trusted-proxy-hops:0}") int trustedProxyHops) {
        this.service = service;
        this.trustedProxyHops = Math.max(0, trustedProxyHops);
    }

    @PostMapping(path = CONTACT, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Accepted> contact(@RequestBody(required = false) String raw, HttpServletRequest req) {
        JsonNode b = object(raw);
        Receipt r = service.contact(new WebsiteIntakeService.ContactInput(text(b, "fullName"), text(b, "email"), text(b, "organization"), text(b, "facilityType"),
                text(b, "message"), text(b, "inquiryType"), text(b, "estimatedBudgetXaf"), integer(b, "bedCapacity"), integer(b, "siteCount"), bool(b, "mobileAppRequired"),
                honeypot(b)), new Submitter(clientAddress(req)), language(b));
        return accepted(r);
    }

    @PostMapping(path = SIGNUP, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Accepted> signup(@RequestBody(required = false) String raw, HttpServletRequest req) {
        JsonNode b = object(raw);
        Receipt r = service.signup(new WebsiteIntakeService.SignupInput(text(b, "facilityType"), text(b, "facilityName"), text(b, "region"), text(b, "town"), text(b, "phone"),
                text(b, "email"), text(b, "licenceNumber"), text(b, "adminName"), text(b, "adminEmail"), text(b, "adminPhone"), text(b, "planId"), bool(b, "termsAccepted"),
                honeypot(b)), new Submitter(clientAddress(req)), language(b));
        return accepted(r);
    }

    private static ResponseEntity<Accepted> accepted(Receipt r) {
        String msg = r.email() == null ? "Thank you, our team will contact you shortly." : "Thank you, our team will contact you at " + r.email() + ".";
        return ResponseEntity.status(HttpStatus.ACCEPTED).cacheControl(CacheControl.noStore())
                .body(new Accepted(r.referenceCode(), r.submittedAt().toString(), WebsiteIntakeService.NEW, msg));
    }

    /** The page language the SPA sends ({@code language}, or {@code locale}): "fr..." is French, anything else (or nothing) English. Never an error. */
    static String language(JsonNode b) {
        for (String f : new String[] {"language", "locale"}) {
            JsonNode n = b.get(f);
            if (n != null && n.isString()) return n.asString().strip().toLowerCase(java.util.Locale.ROOT).startsWith("fr") ? "fr" : "en";
        }
        return "en";
    }

    private static String honeypot(JsonNode b) {
        String a = text(b, "websiteHoneypot"), c = text(b, "website");
        return a != null && !a.isEmpty() ? a : c;
    }

    private static JsonNode object(String raw) {
        if (raw == null || raw.isBlank()) throw new WebsiteIntakeException(Kind.INVALID, "request body is required");
        if (raw.length() > MAX_BODY) throw new WebsiteIntakeException(Kind.INVALID, "request body is too large");
        JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new WebsiteIntakeException(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject()) throw new WebsiteIntakeException(Kind.INVALID, "request body must be a JSON object");
        return b;
    }

    private static String text(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new WebsiteIntakeException(Kind.INVALID, f + " must be a string");
        return n.asString();
    }

    private static Integer integer(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isIntegralNumber() || !n.canConvertToInt()) throw new WebsiteIntakeException(Kind.INVALID, f + " must be an integer");
        return n.intValue();
    }

    private static Boolean bool(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isBoolean()) throw new WebsiteIntakeException(Kind.INVALID, f + " must be true or false");
        return n.booleanValue();
    }

    /** Same rule as the other public routes: the peer address, or the X-Forwarded-For entry written by the configured number of trusted proxies. */
    private String clientAddress(HttpServletRequest req) {
        String peer = req.getRemoteAddr() == null ? "unknown" : req.getRemoteAddr();
        if (trustedProxyHops == 0) return peer;
        String xff = req.getHeader("X-Forwarded-For");
        if (xff == null || xff.isBlank()) return peer;
        String[] parts = xff.split(",");
        String v = parts[Math.max(0, parts.length - trustedProxyHops)].trim();
        return v.isEmpty() || v.length() > 64 ? peer : v;
    }
}
