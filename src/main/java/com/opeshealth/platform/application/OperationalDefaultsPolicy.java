package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.Map;

/**
 * Small operational numbers that were compiled into services (D1207): the first number of the PEC letter-of-guarantee sequence and the default TB DOTS adherence
 * percentage used when an enrolment omits it. Default = the legacy-ported values (8841 and 100). The sequence start only matters the first time a sequence is created.
 */
public class OperationalDefaultsPolicy implements RuleFamilyDefinition {
    public static final String FAMILY = "operational_defaults";

    public record Params(long pecSequenceStart, int tbDotsDefaultAdherencePct) {
        public static Params legacy() { return new Params(8841, 100); }
    }

    public record Resolved(Params params, int versionNo, String label) {}

    @Override public String key() { return FAMILY; }
    @Override public String rule() { return "PEC numbering, TB DOTS enrolment default"; }
    @Override public Map<String, Object> defaults() { return toMap(Params.legacy()); }
    @Override public void validate(Map<String, Object> params) { parse(params); }

    public static Resolved resolve(RulePolicies policies, TenantContext ctx) {
        RulePolicies.Policy p = policies.resolve(ctx, FAMILY, Instant.now());
        return new Resolved(p.isDefault() ? Params.legacy() : parse(p.params()), p.versionNo(), p.label());
    }

    public static Params parse(Map<String, Object> raw) {
        RuleJson j = RuleJson.root(raw).only("pecSequenceStart", "tbDotsDefaultAdherencePct");
        double start = j.num("pecSequenceStart");
        if (start != Math.rint(start) || start < 1 || start > 999_999_999d) throw new RuleJson.ParamsException("params.pecSequenceStart: must be a whole number from 1 to 999999999");
        int pct = j.integer("tbDotsDefaultAdherencePct");
        if (pct < 0 || pct > 100) throw new RuleJson.ParamsException("params.tbDotsDefaultAdherencePct: must be 0-100");
        return new Params((long) start, pct);
    }

    public static Map<String, Object> toMap(Params p) { return RuleJson.map("pecSequenceStart", p.pecSequenceStart(), "tbDotsDefaultAdherencePct", p.tbDotsDefaultAdherencePct()); }
}
