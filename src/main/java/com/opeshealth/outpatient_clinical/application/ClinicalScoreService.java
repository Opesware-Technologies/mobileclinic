package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.domain.scores.ClinicalScores;
import com.opeshealth.outpatient_clinical.domain.scores.ClinicalScores.*;
import com.opeshealth.platform.application.ClinicalGates;
import com.opeshealth.platform.domain.ClinicalGate;
import com.opeshealth.platform.domain.TenantContext;
import java.util.Objects;
import java.util.Set;

/** Stateless published-score calculators. Role first, then the per-tenant gate {@code clinical_scores} (default OFF), then the pure calculation. Nothing is stored. */
public class ClinicalScoreService {
    public static final Set<String> ROLES = Set.of("admin", "clinician");
    private final ClinicalGates gates;

    public ClinicalScoreService(ClinicalGates gates) { this.gates = Objects.requireNonNull(gates, "gates"); }

    /** Role then gate; controllers call this before reading any body value. */
    public void authorize(TenantContext ctx) { allow(ctx); }

    private void allow(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new OutpatientException(Kind.FORBIDDEN, "role not permitted");
        gates.require(ctx, ClinicalGate.CLINICAL_SCORES);
    }

    public Result gcs(TenantContext c, Integer e, Integer v, Integer m) { allow(c); return ClinicalScores.gcs(e, v, m); }
    public Result qsofa(TenantContext c, double rr, double sbp, Integer gcs, Boolean altered) { allow(c); return ClinicalScores.qsofa(rr, sbp, gcs, altered); }
    public Result curb65(TenantContext c, boolean conf, double urea, double rr, double sbp, double dbp, int age) { allow(c); return ClinicalScores.curb65(conf, urea, rr, sbp, dbp, age); }
    public Result sofa(TenantContext c, SofaInput in) { allow(c); return ClinicalScores.sofa(in); }
    public Result apacheII(TenantContext c, ApacheInput in) { allow(c); return ClinicalScores.apacheII(in); }
    public RenalResult cockcroftGault(TenantContext c, int age, double kg, double scr, boolean female) { allow(c); return ClinicalScores.cockcroftGault(age, kg, scr, female); }
    public RenalResult ckdEpi2021(TenantContext c, int age, double scr, boolean female) { allow(c); return ClinicalScores.ckdEpi2021(age, scr, female); }
}
