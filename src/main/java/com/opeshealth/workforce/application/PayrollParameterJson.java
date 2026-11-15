package com.opeshealth.workforce.application;

import com.opeshealth.workforce.domain.CameroonPayroll.Bracket;
import com.opeshealth.workforce.domain.CameroonPayroll.Params;
import com.opeshealth.workforce.domain.CameroonPayroll.Tier;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The JSON document of a payroll parameter set (D800): parsed here for payroll and validated here before the platform admin stores a new set. Throws IllegalArgumentException when malformed. */
public final class PayrollParameterJson {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private PayrollParameterJson() {}

    /** Public for the platform-admin write path, which validates a set before storing it. */
    public static Params parse(long setId, String json) {
        JsonNode n;
        try { n = JSON.readTree(json); } catch (RuntimeException e) { throw new IllegalArgumentException("not valid JSON"); }
        if (n == null || !n.isObject()) throw new IllegalArgumentException("parameters must be a JSON object");
        List<Bracket> br = new ArrayList<>();
        for (JsonNode b : req(n, "irppBrackets")) br.add(new Bracket(d(b, "fromXaf"), b.get("upToXaf") == null || b.get("upToXaf").isNull() ? null : b.get("upToXaf").asDouble(), d(b, "baseXaf"), d(b, "rate")));
        return new Params(setId, d(n, "pensionCeilingXaf"), d(n, "employeePvidRate"), d(n, "employerFamilyAllowanceRate"), d(n, "employerPvidRate"), d(n, "employerWorkInjuryRate"), d(n, "irppAbatementRate"),
                d(n, "irppMonthlyAllowanceXaf"), d(n, "irppMinGrossXaf"), br, d(n, "cacRateOnIrpp"), d(n, "creditFoncierRate"), d(n, "ravDefaultXaf"), tiers(n, "ravTiers"), d(n, "tdlDefaultXaf"), tiers(n, "tdlTiers"));
    }

    private static List<Tier> tiers(JsonNode n, String f) {
        List<Tier> out = new ArrayList<>();
        for (JsonNode t : req(n, f)) out.add(new Tier(d(t, "minGrossXaf"), d(t, "amountXaf")));
        return out;
    }

    private static JsonNode req(JsonNode n, String f) {
        JsonNode v = n.get(f);
        if (v == null || !v.isArray()) throw new IllegalArgumentException(f + " must be a list");
        return v;
    }

    private static double d(JsonNode n, String f) {
        JsonNode v = n.get(f);
        if (v == null || !v.isNumber()) throw new IllegalArgumentException(f + " must be a number");
        return v.asDouble();
    }
}
