package com.opeshealth.revenue_cycle.application;

import com.opeshealth.revenue_cycle.domain.Gateways.Gateway;

/**
 * Outbound port towards a mobile-money provider health endpoint (MTN MoMo / Orange Money). No real adapter exists (it needs provider contracts and secrets management, see BLOCKERS):
 * the only implementation is {@code FailClosedGatewayPing}, which never opens a connection. The TS ping returned a RANDOM latency and healthy unless the app was simulated offline; that is not ported.
 */
public interface GatewayPingPort {
    record Result(String status, String reason) {}

    Result ping(Gateway gateway);
}
