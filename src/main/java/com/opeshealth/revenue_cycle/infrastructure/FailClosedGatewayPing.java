package com.opeshealth.revenue_cycle.infrastructure;

import com.opeshealth.revenue_cycle.application.GatewayPingPort;
import com.opeshealth.revenue_cycle.domain.Gateways.Gateway;

/** Never contacts a provider. Reports the gateway as offline until a real, contract-backed adapter replaces this bean. */
public class FailClosedGatewayPing implements GatewayPingPort {
    @Override
    public Result ping(Gateway gateway) { return new Result("offline", "no provider adapter is configured; the gateway was not contacted"); }
}
