package com.opeshealth.revenue_cycle.application;

import java.util.List;

/** Port to an insurer / payer. Real connectors are NOT built; only {@link MockPayerConnector} exists (deterministic, no network). */
public interface PayerConnector {
    record Line(int sequence, String code, long netXaf) {}
    record Request(String claimNumber, String insurerName, long totalXaf, List<Line> lines) {}
    record Adjudicated(int sequence, long approvedXaf, String reason) {}
    record Result(String outcome, String disposition, long paymentXaf, List<Adjudicated> lines) {}

    String name();

    Result adjudicate(Request request);
}
