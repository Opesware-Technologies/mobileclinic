package com.opeshealth.revenue_cycle.api;

import com.opeshealth.revenue_cycle.application.GatewayRepository.LogPage;
import com.opeshealth.revenue_cycle.domain.Gateways.*;
import java.util.List;

public final class GatewayDtos {
    private GatewayDtos() {}

    /** Key REFERENCES only (names in the secret store); a key value is never accepted or returned. */
    public record GatewayRequest(String provider, String environment, String apiEndpoint, String merchantCode, String callbackWebhookUrl, List<String> scopes, Boolean disbursementEnabled, String primaryKeyRef, String secondaryKeyRef) {}
    public record GatewayUpdateRequest(Long version, String environment, String apiEndpoint, String merchantCode, String callbackWebhookUrl, List<String> scopes, Boolean isActive, Boolean disbursementEnabled, String primaryKeyRef, String secondaryKeyRef) {}
    public record GatewayView(String id, String provider, String environment, String apiEndpoint, String merchantCode, String callbackWebhookUrl, String currency, List<String> scope, boolean isActive, boolean disbursementEnabled,
            String primaryKeyRef, String secondaryKeyRef, String lastPingStatus, String lastPingTimestamp, String createdAt, String updatedAt, long version) {}
    public record GatewayPage(List<GatewayView> items, String nextCursor) {}
    public record PingView(String status, String reason, String pingedAt, GatewayView gateway) {}
    public record GatewayLogRequest(String provider, String scope, String endpoint, Integer httpStatus, String phone, Long amount, String reference, String transactionStatus, String rawResponseSnippet) {}
    public record GatewayLogView(String id, String timestamp, String provider, String scope, String endpoint, Integer httpStatus, String phone, Long amount, String reference, String transactionStatus, String rawResponseSnippet) {}
    public record GatewayLogPage(List<GatewayLogView> items, String nextCursor) {}

    static GatewayView view(Gateway g) {
        return new GatewayView(g.id(), g.provider(), g.environment(), g.apiEndpoint(), g.merchantCode(), g.callbackWebhookUrl(), "XAF", g.scopes(), g.active(), g.disbursementEnabled(), g.primaryKeyRef(), g.secondaryKeyRef(),
                g.lastPingStatus(), g.lastPingAt() == null ? null : g.lastPingAt().toString(), g.createdAt().toString(), g.updatedAt().toString(), g.version());
    }

    static GatewayLogView view(Log l) {
        return new GatewayLogView(l.id(), l.createdAt().toString(), l.provider(), l.scope(), l.endpoint(), l.httpStatus(), l.phoneMasked(), l.amountXaf(), l.reference(), l.transactionStatus(), l.responseSnippet());
    }

    static GatewayLogPage view(LogPage p) { return new GatewayLogPage(p.items().stream().map(GatewayDtos::view).toList(), p.nextCursor()); }
}
