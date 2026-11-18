package com.opeshealth.revenue_cycle.application;

import java.util.ArrayList;
import java.util.List;

/** Deterministic mock payer for tests and demos: insurer names starting with MOCK-DENY are denied (error), MOCK-PARTIAL pays half of every line (partial), everything else is paid in full (complete). */
public class MockPayerConnector implements PayerConnector {
    @Override public String name() { return "mock"; }

    @Override
    public Result adjudicate(Request r) {
        String n = r.insurerName() == null ? "" : r.insurerName().toUpperCase();
        List<Adjudicated> out = new ArrayList<>();
        long paid = 0;
        for (Line l : r.lines()) {
            long approved = n.startsWith("MOCK-DENY") ? 0 : n.startsWith("MOCK-PARTIAL") ? l.netXaf() / 2 : l.netXaf();
            out.add(new Adjudicated(l.sequence(), approved, approved == l.netXaf() ? null : n.startsWith("MOCK-DENY") ? "denied by mock payer" : "partially covered by mock payer"));
            paid += approved;
        }
        if (n.startsWith("MOCK-DENY")) return new Result("error", "Denied (mock payer)", 0, out);
        if (n.startsWith("MOCK-PARTIAL")) return new Result("partial", "Partially approved (mock payer)", paid, out);
        return new Result("complete", "Approved (mock payer)", paid, out);
    }
}
