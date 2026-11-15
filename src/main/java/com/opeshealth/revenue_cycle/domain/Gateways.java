package com.opeshealth.revenue_cycle.domain;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Mobile-money gateway configuration and log (module 53; TS offlineSqlEngine getPaymentGateways/updatePaymentGateway/recordGatewayLog/pingGateway, types PaymentGatewayConfig/GatewayApiLog).
 * A gateway stores only secret REFERENCES (names in the secret store), never a key value (the TS kept masked key strings in the browser).
 */
public final class Gateways {
    private Gateways() {}

    public static class GatewayValidationException extends RuntimeException {
        public GatewayValidationException(String m) { super(m); }
    }

    public static final Set<String> PROVIDERS = Set.of("MTN MoMo", "Orange Money");
    public static final Set<String> ENVIRONMENTS = Set.of("sandbox", "production");
    public static final List<String> SCOPES = List.of("hospital_collection", "platform_subscription");
    public static final Set<String> PING = Set.of("healthy", "degraded", "offline");
    public static final Set<String> TX_STATUS = Set.of("SUCCESSFUL", "PENDING", "FAILED");
    public static final int SNIPPET_MAX = 500;
    /** A reference is a NAME in the secret store; this charset cannot hold a typical raw key with spaces/quotes, and the length is capped. */
    private static final Pattern REF = Pattern.compile("[A-Za-z0-9_./:@-]{1,120}");

    static String need(String v, String what, int max) {
        if (v == null || v.isBlank()) throw new GatewayValidationException(what + " is required");
        String t = v.trim();
        if (t.length() > max) throw new GatewayValidationException(what + " is too long");
        return t;
    }

    static String https(String v, String what) {
        String t = need(v, what, 300);
        if (!t.startsWith("https://") || t.length() < 12) throw new GatewayValidationException(what + " must be an https URL");
        return t;
    }

    static String ref(String v, String what) {
        if (v == null || v.isBlank()) return null;
        String t = v.trim();
        if (!REF.matcher(t).matches()) throw new GatewayValidationException(what + " must be a secret-store reference name (letters, digits, _ . / : @ -), not a key value");
        return t;
    }

    static List<String> checkScopes(List<String> in) {
        if (in == null || in.isEmpty()) throw new GatewayValidationException("at least one scope is required");   // TS: "Must have at least 1 scope"
        List<String> out = in.stream().map(String::trim).distinct().toList();
        for (String s : out) if (!SCOPES.contains(s)) throw new GatewayValidationException("invalid scope");
        return SCOPES.stream().filter(out::contains).toList();
    }

    public record Gateway(String id, String provider, String environment, String apiEndpoint, String merchantCode, String callbackWebhookUrl, List<String> scopes, boolean active, boolean disbursementEnabled,
            String primaryKeyRef, String secondaryKeyRef, String lastPingStatus, Instant lastPingAt, String createdByActor, Instant createdAt, Instant updatedAt, long version) {
        public Gateway {
            if (provider == null || !PROVIDERS.contains(provider)) throw new GatewayValidationException("invalid provider");
            if (environment == null || !ENVIRONMENTS.contains(environment)) throw new GatewayValidationException("invalid environment");
            apiEndpoint = Gateways.https(apiEndpoint, "apiEndpoint");
            merchantCode = Gateways.need(merchantCode, "merchantCode", 80);
            callbackWebhookUrl = Gateways.https(callbackWebhookUrl, "callbackWebhookUrl");
            scopes = Gateways.checkScopes(scopes);
            primaryKeyRef = Gateways.ref(primaryKeyRef, "primaryKeyRef");
            secondaryKeyRef = Gateways.ref(secondaryKeyRef, "secondaryKeyRef");
            if (active && primaryKeyRef == null) throw new GatewayValidationException("a gateway cannot be active without a primaryKeyRef (secret reference)");
        }

        public Gateway with(Update u, Instant at) {
            return new Gateway(id, provider, u.environment() == null ? environment : u.environment(), u.apiEndpoint() == null ? apiEndpoint : u.apiEndpoint(), u.merchantCode() == null ? merchantCode : u.merchantCode(),
                    u.callbackWebhookUrl() == null ? callbackWebhookUrl : u.callbackWebhookUrl(), u.scopes() == null ? scopes : u.scopes(), u.active() == null ? active : u.active(),
                    u.disbursementEnabled() == null ? disbursementEnabled : u.disbursementEnabled(), u.primaryKeyRef() == null ? primaryKeyRef : u.primaryKeyRef(), u.secondaryKeyRef() == null ? secondaryKeyRef : u.secondaryKeyRef(),
                    lastPingStatus, lastPingAt, createdByActor, createdAt, at, version + 1);
        }

        public Gateway pinged(String status, Instant at) {
            return new Gateway(id, provider, environment, apiEndpoint, merchantCode, callbackWebhookUrl, scopes, active, disbursementEnabled, primaryKeyRef, secondaryKeyRef, status, at, createdByActor, createdAt, at, version + 1);
        }
    }

    /** Partial update, as TS updatePaymentGateway(id, Partial). */
    public record Update(long version, String environment, String apiEndpoint, String merchantCode, String callbackWebhookUrl, List<String> scopes, Boolean active, Boolean disbursementEnabled, String primaryKeyRef, String secondaryKeyRef) {}

    public record Log(long seq, String id, String provider, String scope, String endpoint, int httpStatus, String phoneMasked, long amountXaf, String reference, String transactionStatus, String responseSnippet,
            String recordedByActor, Instant createdAt) {
        public Log {
            if (provider == null || !PROVIDERS.contains(provider)) throw new GatewayValidationException("invalid provider");
            if (scope == null || !SCOPES.contains(scope)) throw new GatewayValidationException("invalid scope");
            endpoint = need(endpoint, "endpoint", 300);
            if (httpStatus < 100 || httpStatus > 599) throw new GatewayValidationException("httpStatus must be 100..599");
            if (amountXaf < 0) throw new GatewayValidationException("amount must not be negative");
            reference = need(reference, "reference", 120);
            if (transactionStatus == null || !TX_STATUS.contains(transactionStatus)) throw new GatewayValidationException("invalid transactionStatus");
            responseSnippet = responseSnippet == null ? "" : (responseSnippet.length() > SNIPPET_MAX ? responseSnippet.substring(0, SNIPPET_MAX) : responseSnippet);
        }
    }

    /** The phone is personal data: only the last three digits are kept (TS stored the full number). */
    public static String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) throw new GatewayValidationException("phone is required");
        String t = phone.trim();
        if (t.length() > 40) throw new GatewayValidationException("phone is too long");
        StringBuilder b = new StringBuilder();
        int digits = 0;
        for (int i = t.length() - 1; i >= 0; i--) if (Character.isDigit(t.charAt(i))) digits++;
        int seen = 0;
        for (char c : t.toCharArray()) {
            if (Character.isDigit(c)) { seen++; b.append(digits - seen < 3 ? c : '*'); } else b.append(c);
        }
        return b.toString();
    }
}
