package com.opeshealth.specialty_pack;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.specialty_pack.application.SpecialtyPackService;
import com.opeshealth.specialty_pack.domain.SpecialtyPack;
import com.opeshealth.specialty_pack.domain.SpecialtyPack.*;
import com.opeshealth.specialty_pack.domain.CapChecklist;
import com.opeshealth.specialty_pack.domain.SpecialtyRules;
import com.opeshealth.specialty_pack.domain.SpecialtyRules.Params;
import com.opeshealth.specialty_pack.infrastructure.JdbcSpecialtyPackRepository;
import com.opeshealth.specialty_pack.infrastructure.OutboxSpecialtyPackEvents;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Standards-based typed depth of modules 13, 15, 25, 26, 27, 30, 31 (D5500): golden vectors of the published rules (pure), then roles, clinic parameters, idempotency, If-Match, facility scope and RLS on real PostgreSQL as the NOBYPASSRLS role. */
class SpecialtyPackTest {
    private static EmbeddedPostgres pg;
    private static SpecialtyPackService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(SpecialtyPackTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE m_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_s1','S1'),('ten_s2','S2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("m_login", "postgres"), "m_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new SpecialtyPackService(tx, new JdbcSpecialtyPackRepository(app), new OutboxSpecialtyPackEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("f1"), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static Evaluation e(String code, Map<String, Object> in, Map<String, String> p) { return SpecialtyRules.ALL.get(code).evaluate(in, new Params(p)); }

    private static Map<String, Object> m(Object... kv) {
        Map<String, Object> r = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) r.put((String) kv[i], kv[i + 1]);
        return r;
    }

    // ---- golden vectors ---------------------------------------------------------------------------------------------------------
    private static final Map<String, String> ECG = Map.of("heartRateMinBpm", "50", "heartRateMaxBpm", "100", "prMinMs", "120", "prMaxMs", "200", "qrsMaxMs", "120", "qtcMaxMsMale", "450", "qtcMaxMsFemale", "460", "qtcFormula", "bazett");

    @Test
    void ecgIntervalsUseClinicRangesAndQtcFormula() {
        var ok = m("heartRateBpm", 60, "prMs", 160, "qrsMs", 90, "qtMs", 400, "sex", "male");
        var r = e("ecg_intervals", ok, ECG);
        assertThat(r.band()).isEqualTo("within_clinic_ranges");
        assertThat(r.score().doubleValue()).isEqualTo(400.0);                                       // RR 1.0 s: QTc = QT
        var qt = m("heartRateBpm", 75, "prMs", 160, "qrsMs", 90, "qtMs", 405, "sex", "male");      // RR 0.8 s: Bazett 405/sqrt(0.8) = 452.8
        assertThat(e("ecg_intervals", qt, ECG).score().doubleValue()).isEqualTo(452.8);
        assertThat(e("ecg_intervals", qt, ECG).flags()).containsExactly("qtc_above_clinic_range");   // male limit 450
        var fem = new HashMap<>(qt); fem.put("sex", "female");
        assertThat(e("ecg_intervals", fem, ECG).flags()).isEmpty();                                  // female limit 460 (clinic parameter)
        var frid = new HashMap<>(ECG); frid.put("qtcFormula", "fridericia");
        assertThat(e("ecg_intervals", qt, frid).score().doubleValue()).isEqualTo(436.3);            // 405 / cbrt(0.8)
        var bad = m("heartRateBpm", 45, "prMs", 210, "qrsMs", 130, "qtMs", 400, "sex", "male");
        assertThat(e("ecg_intervals", bad, ECG).flags()).containsExactly("heart_rate_below_clinic_range", "pr_above_clinic_range", "qrs_above_clinic_range");
        Assertions.assertThrows(NotConfigured.class, () -> e("ecg_intervals", ok, Map.of("heartRateMinBpm", "50")));      // no built-in default
        var noFormula = new HashMap<>(ECG); noFormula.put("qtcFormula", "hodges");
        Assertions.assertThrows(NotConfigured.class, () -> e("ecg_intervals", ok, noFormula));
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("ecg_intervals", m("heartRateBpm", 10, "prMs", 160, "qrsMs", 90, "qtMs", 400, "sex", "male"), ECG));
    }

    @Test
    void spirometryFollowsAtsErs2019QualityAndLlnOrClinicRatio() {
        var p = Map.of("fixedRatioCutoff", "0.70");
        var good = m("acceptableManoeuvres", 3, "fvcLargestL", 4.0, "fvcSecondLargestL", 3.9, "fev1LargestL", 3.2, "fev1SecondLargestL", 3.15);
        assertThat(e("spirometry_ats_ers_2019", good, p).band()).isEqualTo("normal_pattern");
        assertThat(e("spirometry_ats_ers_2019", good, p).score().doubleValue()).isEqualTo(0.8);
        var few = new HashMap<>(good); few.put("acceptableManoeuvres", 2);
        assertThat(e("spirometry_ats_ers_2019", few, p).flags()).containsExactly("fewer_than_three_acceptable_manoeuvres");
        var rep = new HashMap<>(good); rep.put("fvcSecondLargestL", 3.8);                           // 0.200 L apart: above 0.150 L
        assertThat(e("spirometry_ats_ers_2019", rep, p).band()).isEqualTo("quality_not_acceptable");
        assertThat(e("spirometry_ats_ers_2019", rep, p).flags()).containsExactly("fvc_repeatability_not_met");
        var edge = new HashMap<>(good); edge.put("fvcSecondLargestL", 3.85);                       // exactly 0.150 L: acceptable
        assertThat(e("spirometry_ats_ers_2019", edge, p).band()).isEqualTo("normal_pattern");
        var small = m("acceptableManoeuvres", 3, "fvcLargestL", 0.9, "fvcSecondLargestL", 0.78, "fev1LargestL", 0.7, "fev1SecondLargestL", 0.7);   // FVC at most 1.0 L: tolerance 0.100 L
        assertThat(e("spirometry_ats_ers_2019", small, p).flags()).containsExactly("fvc_repeatability_not_met");
        var obs = m("acceptableManoeuvres", 3, "fvcLargestL", 4.0, "fvcSecondLargestL", 3.95, "fev1LargestL", 2.4, "fev1SecondLargestL", 2.35, "fev1ZScore", -3.0);
        var o = e("spirometry_ats_ers_2019", obs, p);
        assertThat(o.band()).isEqualTo("obstructive_pattern");
        assertThat(o.details()).containsEntry("fev1Severity", "moderate");
        var near = m("acceptableManoeuvres", 3, "fvcLargestL", 4.0, "fvcSecondLargestL", 3.95, "fev1LargestL", 2.72, "fev1SecondLargestL", 2.7);   // ratio 0.680
        assertThat(e("spirometry_ats_ers_2019", near, p).band()).isEqualTo("obstructive_pattern");   // clinic fixed ratio 0.70
        var withLln = new HashMap<>(near); withLln.put("fev1FvcLln", 0.65);
        assertThat(e("spirometry_ats_ers_2019", withLln, p).band()).isEqualTo("normal_pattern");      // the lab's LLN wins over the fixed ratio
        var restr = new HashMap<>(good); restr.put("fvcLln", 4.5);
        assertThat(e("spirometry_ats_ers_2019", restr, p).band()).isEqualTo("possible_restriction_confirm_with_lung_volumes");
        Assertions.assertThrows(NotConfigured.class, () -> e("spirometry_ats_ers_2019", good, Map.of()));
    }

    @Test
    void dentalFdiNotationAndPeriodontalProbing() {
        var t16 = SpecialtyRules.Tooth.parse("16");
        assertThat(t16.quadrant()).isEqualTo(1);
        assertThat(t16.type()).isEqualTo("first_molar");
        assertThat(t16.primary()).isFalse();
        var t75 = SpecialtyRules.Tooth.parse("75");
        assertThat(t75.primary()).isTrue();
        assertThat(t75.quadrant()).isEqualTo(3);
        assertThat(t75.type()).isEqualTo("second_molar");
        assertThat(SpecialtyRules.Tooth.parse("48").type()).isEqualTo("third_molar");
        for (String bad : new String[] {"19", "56", "09", "90", "1", "123", "a1", "", "50", "10"}) Assertions.assertThrows(IllegalArgumentException.class, () -> SpecialtyRules.Tooth.parse(bad), bad);
        var r = e("dental_tooth_record", m("tooth", "16", "condition", "caries", "surfaces", "MOD"), Map.of());
        assertThat(r.band()).isEqualTo("caries");
        assertThat(r.flags()).containsExactly("caries_needs_treatment_plan");
        assertThat(e("dental_tooth_record", m("tooth", "54", "condition", "sound"), Map.of()).flags()).containsExactly("primary_tooth");
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("dental_tooth_record", m("tooth", "16", "condition", "caries", "surfaces", "I"), Map.of()));   // incisal edge only on anterior teeth
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("dental_tooth_record", m("tooth", "11", "condition", "caries", "surfaces", "O"), Map.of()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("dental_tooth_record", m("tooth", "16", "condition", "caries", "surfaces", "MM"), Map.of()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("dental_tooth_record", m("tooth", "16", "condition", "missing", "surfaces", "M"), Map.of()));

        var p = Map.of("pocketAlertMm", "4", "bleedingAlertPercent", "30");
        var pr = e("periodontal_probing", m("tooth", "16", "probingDepthsMm", List.of(3, 2, 3, 4, 2, 3), "recessionMm", List.of(0, 0, 0, 1, 0, 0), "bleedingOnProbing", List.of(true, false, false, true, false, false)), p);
        assertThat(pr.band()).isEqualTo("periodontal_alert");
        assertThat(pr.flags()).containsExactly("probing_depth_at_or_above_clinic_alert", "bleeding_at_or_above_clinic_alert");     // 2 of 6 = 33.3 percent
        assertThat(pr.score().intValue()).isEqualTo(5);                                                                           // CAL = 4 + 1
        var clean = e("periodontal_probing", m("tooth", "16", "probingDepthsMm", List.of(2, 2, 2, 2, 2, 2), "recessionMm", List.of(0, 0, 0, 0, 0, 0), "bleedingOnProbing", List.of(false, false, false, false, false, false)), p);
        assertThat(clean.band()).isEqualTo("within_clinic_limits");
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("periodontal_probing", m("tooth", "16", "probingDepthsMm", List.of(2, 2, 2), "recessionMm", List.of(0, 0, 0, 0, 0, 0), "bleedingOnProbing", List.of(false, false, false, false, false, false)), p));
        Assertions.assertThrows(NotConfigured.class, () -> e("periodontal_probing", m("tooth", "16", "probingDepthsMm", List.of(2, 2, 2, 2, 2, 2), "recessionMm", List.of(0, 0, 0, 0, 0, 0), "bleedingOnProbing", List.of(false, false, false, false, false, false)), Map.of()));
    }

    @Test
    void visualAcuityConversionsAndIop() {
        var six = e("visual_acuity", m("eye", "right", "correction", "unaided", "snellenNumerator", 6, "snellenDenominator", 6), Map.of());
        assertThat(six.score().doubleValue()).isEqualTo(0.0);
        assertThat(six.band()).isEqualTo("no_impairment");
        assertThat(six.details()).containsEntry("snellen20ft", "20/20");
        var s12 = e("visual_acuity", m("eye", "right", "correction", "unaided", "snellenNumerator", 6, "snellenDenominator", 12), Map.of());
        assertThat(s12.score().doubleValue()).isEqualTo(0.30);
        assertThat(s12.band()).isEqualTo("no_impairment");                                           // ICD-11: mild starts WORSE than 6/12
        assertThat(e("visual_acuity", m("eye", "left", "correction", "spectacles", "snellenNumerator", 20, "snellenDenominator", 40), Map.of()).details()).containsEntry("snellen6m", "6/12").containsEntry("decimal", new java.math.BigDecimal("0.500"));
        assertThat(e("visual_acuity", m("eye", "left", "correction", "spectacles", "snellenNumerator", 6, "snellenDenominator", 18), Map.of()).band()).isEqualTo("mild_impairment");
        assertThat(e("visual_acuity", m("eye", "left", "correction", "spectacles", "snellenNumerator", 6, "snellenDenominator", 24), Map.of()).band()).isEqualTo("moderate_impairment");
        assertThat(e("visual_acuity", m("eye", "left", "correction", "spectacles", "snellenNumerator", 6, "snellenDenominator", 60), Map.of()).band()).isEqualTo("moderate_impairment");
        assertThat(e("visual_acuity", m("eye", "left", "correction", "spectacles", "snellenNumerator", 3, "snellenDenominator", 60), Map.of()).band()).isEqualTo("severe_impairment");
        var bl = e("visual_acuity", m("eye", "left", "correction", "unaided", "snellenNumerator", 1, "snellenDenominator", 60), Map.of());
        assertThat(bl.band()).isEqualTo("blindness");
        assertThat(bl.flags()).containsExactly("blindness_category");
        var lm = e("visual_acuity", m("eye", "both", "correction", "best_corrected", "logmar", 0.3), Map.of());
        assertThat(lm.details()).containsEntry("snellen6m", "6/12").containsEntry("snellen20ft", "20/40");
        var cf = e("visual_acuity", m("eye", "right", "correction", "unaided", "qualitative", "counting_fingers"), Map.of());
        assertThat(cf.band()).isEqualTo("blindness");
        assertThat(cf.score()).isNull();
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("visual_acuity", m("eye", "right", "correction", "unaided", "logmar", 0.3, "qualitative", "hand_motion"), Map.of()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("visual_acuity", m("eye", "right", "correction", "unaided", "snellenNumerator", 6), Map.of()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("visual_acuity", m("eye", "right", "correction", "unaided"), Map.of()));

        var p = Map.of("iopHighMmHg", "21", "iopCriticalMmHg", "30", "interEyeDifferenceMmHg", "5");
        assertThat(e("intraocular_pressure", m("eye", "right", "iopMmHg", 18, "method", "goldmann_applanation"), p).band()).isEqualTo("within_clinic_limit");
        assertThat(e("intraocular_pressure", m("eye", "right", "iopMmHg", 21, "method", "goldmann_applanation"), p).band()).isEqualTo("within_clinic_limit");     // limit itself is within
        assertThat(e("intraocular_pressure", m("eye", "right", "iopMmHg", 24, "method", "rebound"), p).flags()).containsExactly("iop_above_clinic_high_limit");
        assertThat(e("intraocular_pressure", m("eye", "right", "iopMmHg", 31, "method", "rebound"), p).flags()).containsExactly("iop_above_clinic_high_limit", "iop_critical_review_now");
        assertThat(e("intraocular_pressure", m("eye", "right", "iopMmHg", 20, "method", "rebound", "otherEyeIopMmHg", 14), p).flags()).containsExactly("inter_eye_difference_above_clinic_limit");
        Assertions.assertThrows(NotConfigured.class, () -> e("intraocular_pressure", m("eye", "right", "iopMmHg", 18, "method", "rebound"), Map.of("iopHighMmHg", "21", "iopCriticalMmHg", "20", "interEyeDifferenceMmHg", "5")));
        Assertions.assertThrows(NotConfigured.class, () -> e("intraocular_pressure", m("eye", "right", "iopMmHg", 18, "method", "rebound"), Map.of()));
    }

    private static Map<String, Object> aud(int rightAc, int leftAc) {
        Map<String, Object> r = new HashMap<>();
        for (int hz : new int[] {500, 1000, 2000, 4000}) { r.put("acR" + hz, rightAc); r.put("acL" + hz, leftAc); }
        return r;
    }

    @Test
    void audiometryGradesFollowWho2021() {
        var none = Map.<String, String>of();
        assertThat(e("pure_tone_audiometry", aud(10, 10), none).band()).isEqualTo("normal_hearing");
        assertThat(e("pure_tone_audiometry", aud(19, 19), none).band()).isEqualTo("normal_hearing");
        assertThat(e("pure_tone_audiometry", aud(20, 20), none).band()).isEqualTo("mild");
        assertThat(e("pure_tone_audiometry", aud(35, 35), none).band()).isEqualTo("moderate");
        assertThat(e("pure_tone_audiometry", aud(50, 50), none).band()).isEqualTo("moderately_severe");
        assertThat(e("pure_tone_audiometry", aud(65, 65), none).band()).isEqualTo("severe");
        assertThat(e("pure_tone_audiometry", aud(80, 80), none).band()).isEqualTo("profound");
        assertThat(e("pure_tone_audiometry", aud(95, 95), none).band()).isEqualTo("complete_or_total");
        var uni = e("pure_tone_audiometry", aud(10, 40), none);                                     // the BETTER ear grades; poorer 35 dB or more with better under 20 is unilateral
        assertThat(uni.band()).isEqualTo("normal_hearing");
        assertThat(uni.flags()).containsExactly("unilateral_hearing_loss");
        assertThat(uni.details()).containsEntry("leftGrade", "moderate");
        var pta = aud(10, 10); pta.put("acR500", 30); pta.put("acR1000", 20);                      // (30+20+10+10)/4 = 17.5
        assertThat(e("pure_tone_audiometry", pta, none).details()).containsEntry("ptaRightDb", new java.math.BigDecimal("17.5"));
        var cond = aud(40, 10); for (int hz : new int[] {500, 1000, 2000, 4000}) cond.put("bcR" + hz, 10);
        assertThat(e("pure_tone_audiometry", cond, Map.of("airBoneGapDb", "10")).details()).containsEntry("rightType", "conductive");
        var sn = aud(40, 10); for (int hz : new int[] {500, 1000, 2000, 4000}) sn.put("bcR" + hz, 40);
        assertThat(e("pure_tone_audiometry", sn, Map.of("airBoneGapDb", "10")).details()).containsEntry("rightType", "sensorineural");
        var mixed = aud(45, 10); for (int hz : new int[] {500, 1000, 2000, 4000}) mixed.put("bcR" + hz, 25);
        assertThat(e("pure_tone_audiometry", mixed, Map.of("airBoneGapDb", "10")).details()).containsEntry("rightType", "mixed");
        Assertions.assertThrows(NotConfigured.class, () -> e("pure_tone_audiometry", cond, none));                                   // the air-bone gap criterion is the clinic's
        var partial = aud(40, 10); partial.put("bcR500", 10);
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("pure_tone_audiometry", partial, Map.of("airBoneGapDb", "10")));
        var missing = aud(40, 10); missing.remove("acL4000");
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("pure_tone_audiometry", missing, none));
    }

    @Test
    void cardiologyScoresCitePublishedDefinitions() {
        var none = Map.<String, String>of();
        var base = new HashMap<String, Object>(m("age", 66, "sex", "male", "heartFailure", false, "hypertension", true, "diabetes", false, "priorStrokeTiaOrThromboembolism", false, "vascularDisease", false));
        var hi = e("cha2ds2_vasc", base, none);
        assertThat(hi.score().intValue()).isEqualTo(2);
        assertThat(hi.band()).isEqualTo("high_risk");
        assertThat(hi.flags()).containsExactly("guideline_oral_anticoagulation_recommended");
        var fem = new HashMap<>(base); fem.put("sex", "female"); fem.put("hypertension", false);   // age 65-74 (1) + female (1) = 2, but the sex point alone is not an indication: ESC 2020 recommends at 3 for women
        assertThat(e("cha2ds2_vasc", fem, none).score().intValue()).isEqualTo(2);
        assertThat(e("cha2ds2_vasc", fem, none).band()).isEqualTo("intermediate_risk");
        var f40 = new HashMap<>(fem); f40.put("age", 40);
        assertThat(e("cha2ds2_vasc", f40, none).band()).isEqualTo("low_risk");
        var allYes = m("age", 80, "sex", "female", "heartFailure", true, "hypertension", true, "diabetes", true, "priorStrokeTiaOrThromboembolism", true, "vascularDisease", true);
        assertThat(e("cha2ds2_vasc", allYes, none).score().intValue()).isEqualTo(9);              // maximum
        assertThat(e("cha2ds2_vasc", m("age", 50, "sex", "male", "heartFailure", false, "hypertension", false, "diabetes", false, "priorStrokeTiaOrThromboembolism", false, "vascularDisease", false), none).band()).isEqualTo("low_risk");
        assertThat(e("cha2ds2_vasc", m("age", 75, "sex", "male", "heartFailure", false, "hypertension", false, "diabetes", false, "priorStrokeTiaOrThromboembolism", false, "vascularDisease", false), none).score().intValue()).isEqualTo(2);   // age 75 = 2 points

        var h = e("heart_score", m("history", 2, "ecg", 1, "age", 70, "riskFactorCount", 3, "atheroscleroticDisease", false, "troponinTimesUpperLimit", 4.0), none);
        assertThat(h.score().intValue()).isEqualTo(2 + 1 + 2 + 2 + 2);
        assertThat(h.band()).isEqualTo("high");
        assertThat(e("heart_score", m("history", 0, "ecg", 0, "age", 40, "riskFactorCount", 0, "atheroscleroticDisease", false, "troponinTimesUpperLimit", 0.5), none).band()).isEqualTo("low");
        assertThat(e("heart_score", m("history", 1, "ecg", 1, "age", 50, "riskFactorCount", 1, "atheroscleroticDisease", false, "troponinTimesUpperLimit", 1.0), none).score().intValue()).isEqualTo(4);   // troponin 1.0x = normal limit: 0
        assertThat(e("heart_score", m("history", 1, "ecg", 1, "age", 50, "riskFactorCount", 1, "atheroscleroticDisease", false, "troponinTimesUpperLimit", 1.0), none).band()).isEqualTo("moderate");
        assertThat(e("heart_score", m("history", 0, "ecg", 0, "age", 44, "riskFactorCount", 0, "atheroscleroticDisease", false, "troponinTimesUpperLimit", 3.0), none).score().intValue()).isEqualTo(1);        // 3.0x: 1 point
        assertThat(e("heart_score", m("history", 0, "ecg", 0, "age", 44, "riskFactorCount", 0, "atheroscleroticDisease", false, "troponinTimesUpperLimit", 3.1), none).score().intValue()).isEqualTo(2);
        assertThat(e("heart_score", m("history", 0, "ecg", 0, "age", 45, "riskFactorCount", 0, "atheroscleroticDisease", true, "troponinTimesUpperLimit", 0), none).score().intValue()).isEqualTo(3);        // age 1 + disease 2
        assertThat(e("heart_score", m("history", 0, "ecg", 0, "age", 65, "riskFactorCount", 2, "atheroscleroticDisease", false, "troponinTimesUpperLimit", 0), none).score().intValue()).isEqualTo(3);        // age 2 + risk factors 1
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("heart_score", m("history", 3, "ecg", 0, "age", 45, "riskFactorCount", 0, "atheroscleroticDisease", false, "troponinTimesUpperLimit", 0), none));

        var iv = e("nyha_class", m("nyhaClass", "IV"), none);
        assertThat(iv.score().intValue()).isEqualTo(4);
        assertThat(iv.flags()).containsExactly("symptoms_at_rest");
        assertThat(iv.details().get("definition").toString()).contains("Symptoms of heart failure at rest");
        assertThat(e("nyha_class", m("nyhaClass", "II"), none).details().get("definition").toString()).startsWith("Slight limitation");
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("nyha_class", m("nyhaClass", "V"), none));
    }

    private static Map<String, Object> nih(Object... kv) {
        Map<String, Object> r = new HashMap<>();
        for (String k : List.of("levelOfConsciousness", "locQuestions", "locCommands", "bestGaze", "visual", "facialPalsy", "motorArmLeft", "motorArmRight", "motorLegLeft", "motorLegRight", "limbAtaxia", "sensory", "bestLanguage", "dysarthria", "extinctionInattention")) r.put(k, 0);
        for (int i = 0; i < kv.length; i += 2) r.put((String) kv[i], kv[i + 1]);
        return r;
    }

    @Test
    void neurologyNihssGcsAndMrs() {
        var none = Map.<String, String>of();
        assertThat(e("nihss", nih(), none).band()).isEqualTo("no_stroke_symptoms");
        var max = nih("levelOfConsciousness", 3, "locQuestions", 2, "locCommands", 2, "bestGaze", 2, "visual", 3, "facialPalsy", 3, "motorArmLeft", 4, "motorArmRight", 4, "motorLegLeft", 4, "motorLegRight", 4, "limbAtaxia", 2, "sensory", 2, "bestLanguage", 3, "dysarthria", 2, "extinctionInattention", 2);
        assertThat(e("nihss", max, none).score().intValue()).isEqualTo(42);                          // the item bounds sum to 42
        assertThat(e("nihss", max, none).band()).isEqualTo("severe_stroke");
        assertThat(e("nihss", nih("motorArmLeft", 4), none).band()).isEqualTo("minor_stroke");
        assertThat(e("nihss", nih("motorArmLeft", 4, "limbAtaxia", 1), none).band()).isEqualTo("moderate_stroke");
        assertThat(e("nihss", nih("motorArmLeft", 4, "motorArmRight", 4, "motorLegLeft", 4, "motorLegRight", 3), none).band()).isEqualTo("moderate_stroke");           // 15
        assertThat(e("nihss", nih("motorArmLeft", 4, "motorArmRight", 4, "motorLegLeft", 4, "motorLegRight", 4), none).band()).isEqualTo("moderate_to_severe_stroke");  // 16
        assertThat(e("nihss", nih("motorArmLeft", 4, "motorArmRight", 4, "motorLegLeft", 4, "motorLegRight", 4, "bestLanguage", 3, "facialPalsy", 1), none).band()).isEqualTo("moderate_to_severe_stroke");   // 20
        assertThat(e("nihss", nih("motorArmLeft", 4, "motorArmRight", 4, "motorLegLeft", 4, "motorLegRight", 4, "bestLanguage", 3, "facialPalsy", 1, "dysarthria", 1), none).flags()).containsExactly("severe_score_21_or_more");   // 21
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("nihss", nih("facialPalsy", 4), none));          // item bound 3
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("nihss", nih("limbAtaxia", 3), none));           // item bound 2
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("nihss", nih("motorArmLeft", -1), none));
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("nihss", nih("motorArmLeft", 1.5), none));
        var short1 = nih(); short1.remove("sensory");
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("nihss", short1, none));

        assertThat(e("glasgow_coma_scale", m("eye", 4, "verbal", 5, "motor", 6), none).band()).isEqualTo("mild");
        assertThat(e("glasgow_coma_scale", m("eye", 4, "verbal", 5, "motor", 6), none).details()).containsEntry("components", "E4V5M6");
        assertThat(e("glasgow_coma_scale", m("eye", 3, "verbal", 4, "motor", 6), none).band()).isEqualTo("mild");         // 13
        assertThat(e("glasgow_coma_scale", m("eye", 3, "verbal", 3, "motor", 6), none).band()).isEqualTo("moderate");     // 12
        assertThat(e("glasgow_coma_scale", m("eye", 2, "verbal", 2, "motor", 5), none).band()).isEqualTo("moderate");     // 9
        var g8 = e("glasgow_coma_scale", m("eye", 2, "verbal", 2, "motor", 4), none);
        assertThat(g8.band()).isEqualTo("severe");
        assertThat(g8.flags()).containsExactly("gcs_8_or_less");
        assertThat(e("glasgow_coma_scale", m("eye", 1, "verbal", 1, "motor", 1), none).score().intValue()).isEqualTo(3);
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("glasgow_coma_scale", m("eye", 0, "verbal", 1, "motor", 1), none));
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("glasgow_coma_scale", m("eye", 1, "verbal", 1, "motor", 7), none));

        assertThat(e("modified_rankin_scale", m("grade", 0), none).band()).isEqualTo("independent");
        assertThat(e("modified_rankin_scale", m("grade", 2), none).band()).isEqualTo("independent");
        assertThat(e("modified_rankin_scale", m("grade", 3), none).band()).isEqualTo("dependent");
        assertThat(e("modified_rankin_scale", m("grade", 5), none).details().get("definition").toString()).contains("bedridden");
        assertThat(e("modified_rankin_scale", m("grade", 6), none).band()).isEqualTo("dead");
        Assertions.assertThrows(IllegalArgumentException.class, () -> e("modified_rankin_scale", m("grade", 7), none));
    }

    private static Map<String, Object> checklist() {
        return m("protocol", "Test Protocol", "version", "1.0.0.0", "sections", List.of(m("id", "s1", "title", "Specimen", "questions", List.of(
                m("id", "procedure", "text", "Procedure", "type", "single", "required", true, "choices", List.of("Lumpectomy", "Mastectomy"), "allowOther", true),
                m("id", "size", "text", "Tumour size (mm)", "type", "number", "required", true, "min", 0, "max", 500),
                m("id", "margins", "text", "Margins", "type", "multi", "choices", List.of("Negative", "Positive"), "requiredWhen", m("id", "procedure", "equals", "Mastectomy")),
                m("id", "comment", "text", "Comment", "type", "text")))));
    }

    @Test
    void capSynopticValidatesAnswersAgainstTheImportedDefinition() {
        var def = checklist();
        var rule = SpecialtyRules.ALL.get("cap_synoptic");
        assertThat(rule.checklist()).isTrue();
        var ok = rule.evaluate(m("checklistCode", "t", "answers", m("procedure", "Lumpectomy", "size", 12)), new Params(Map.of(), def));
        assertThat(ok.band()).isEqualTo("complete");
        assertThat(ok.score().intValue()).isEqualTo(2);
        assertThat(ok.edition()).isEqualTo("CAP checklist Test Protocol 1.0.0.0");
        var inc = rule.evaluate(m("checklistCode", "t", "answers", m("procedure", "Mastectomy", "size", 10)), new Params(Map.of(), def));       // conditional element required after a mastectomy
        assertThat(inc.band()).isEqualTo("incomplete");
        assertThat(inc.flags()).containsExactly("missing_required:margins");
        var inc2 = rule.evaluate(m("checklistCode", "t", "answers", m("procedure", "Lumpectomy")), new Params(Map.of(), def));
        assertThat(inc2.flags()).containsExactly("missing_required:size");
        assertThat(rule.evaluate(m("checklistCode", "t", "answers", m("procedure", "other:segmental resection", "size", 1, "margins", List.of("Negative"))), new Params(Map.of(), def)).band()).isEqualTo("complete");
        Assertions.assertThrows(IllegalArgumentException.class, () -> rule.evaluate(m("checklistCode", "t", "answers", m("procedure", "Biopsy", "size", 1)), new Params(Map.of(), def)));          // not a choice
        Assertions.assertThrows(IllegalArgumentException.class, () -> rule.evaluate(m("checklistCode", "t", "answers", m("procedure", "Lumpectomy", "size", 600)), new Params(Map.of(), def)));   // above the checklist range
        Assertions.assertThrows(IllegalArgumentException.class, () -> rule.evaluate(m("checklistCode", "t", "answers", m("nope", "x")), new Params(Map.of(), def)));                           // unknown question
        Assertions.assertThrows(IllegalArgumentException.class, () -> rule.evaluate(m("checklistCode", "t", "answers", m("margins", List.of("Maybe"))), new Params(Map.of(), def)));
        Assertions.assertThrows(NotConfigured.class, () -> rule.evaluate(m("checklistCode", "t", "answers", m()), new Params(Map.of())));                                                       // no imported definition

        assertThat(CapChecklist.validate(def).questionCount()).isEqualTo(4);
        var dupBase = checklist(); var dupSec0 = (Map<String, Object>) ((List<?>) dupBase.get("sections")).get(0);
        var dupQs = new java.util.ArrayList<Object>((List<?>) dupSec0.get("questions")); dupQs.add(m("id", "size", "text", "again", "type", "text"));
        var dupSec = new java.util.HashMap<String, Object>(dupSec0); dupSec.put("questions", dupQs);
        var dup = new java.util.HashMap<String, Object>(dupBase); dup.put("sections", List.of(dupSec));
        Assertions.assertThrows(IllegalArgumentException.class, () -> CapChecklist.validate(dup));
        var extra = checklist(); extra.put("extra", 1);
        Assertions.assertThrows(IllegalArgumentException.class, () -> CapChecklist.validate(extra));
        var noChoices = m("protocol", "P", "version", "1", "sections", List.of(m("questions", List.of(m("id", "q", "text", "t", "type", "single")))));
        Assertions.assertThrows(IllegalArgumentException.class, () -> CapChecklist.validate(noChoices));
        var badWhen = m("protocol", "P", "version", "1", "sections", List.of(m("questions", List.of(m("id", "q", "text", "t", "type", "text", "requiredWhen", m("id", "ghost", "equals", "x"))))));
        Assertions.assertThrows(IllegalArgumentException.class, () -> CapChecklist.validate(badWhen));
        Assertions.assertThrows(IllegalArgumentException.class, () -> CapChecklist.validate(null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> CapChecklist.validate(m("protocol", "P", "version", "1", "sections", List.of())));
    }

    @Test
    void everyModuleHasARuleCitingItsStandardAndRejectsBadInput() {
        for (String module : List.of("anatomic_pathology", "procedure_diagnostics", "dental", "ophthalmology", "ent", "cardiology", "neurology")) assertThat(SpecialtyRules.forModule(module)).as(module).isNotEmpty();
        for (var d : SpecialtyRules.ALL.values()) {
            assertThat(d.rule().standard()).isNotBlank();
            assertThat(d.rule().edition()).isNotBlank();
            assertThat(d.rule().citation()).isNotBlank();
            Assertions.assertThrows(IllegalArgumentException.class, () -> d.evaluate(Map.of("not_an_input", 1), new Params(Map.of())));
            Assertions.assertThrows(IllegalArgumentException.class, () -> d.evaluate(Map.of(), new Params(Map.of(), d.checklist() ? checklist() : null)));
        }
        assertThat(SpecialtyPack.VERIFICATION_BANNER).startsWith("verification required");
    }

    // ---- review regressions ----------------------------------------------------------------------------------------------------
    @Test
    void spirometryComparesTheUnroundedRatioWithTheLimit() {
        var p = Map.of("fixedRatioCutoff", "0.7");
        var below = m("acceptableManoeuvres", 3, "fvcLargestL", 4.0, "fvcSecondLargestL", 3.95, "fev1LargestL", 2.799, "fev1SecondLargestL", 2.75);   // 0.69975: below 0.7 although it reports as 0.700
        var o = e("spirometry_ats_ers_2019", below, p);
        assertThat(o.band()).isEqualTo("obstructive_pattern");
        assertThat(o.score()).isEqualByComparingTo("0.700");                                       // only the reported value is rounded
        var withLln = new HashMap<>(below); withLln.put("fev1FvcLln", 0.7);
        assertThat(e("spirometry_ats_ers_2019", withLln, Map.of()).band()).isEqualTo("obstructive_pattern");
        var at = new HashMap<>(below); at.put("fev1LargestL", 2.8);                                // exactly at the limit: not below it
        assertThat(e("spirometry_ats_ers_2019", at, p).band()).isEqualTo("normal_pattern");
    }

    @Test
    void wholeNumberInputsAreCheckedBeforeAnyNarrowing() {
        for (Object bad : List.of(4294967296L, 4294967299L, -4294967293L, 4.294967296E9, new java.math.BigInteger("18446744073709551619"), 3.5, new java.math.BigDecimal("3.0000000000000000001"), Double.NaN, Double.POSITIVE_INFINITY)) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> e("glasgow_coma_scale", m("eye", bad, "verbal", 2, "motor", 4), Map.of()), String.valueOf(bad));   // 4294967299 would wrap to 3
        }
        assertThat(e("glasgow_coma_scale", m("eye", 3.0, "verbal", new java.math.BigDecimal("2.00"), "motor", 4L), Map.of()).score().intValue()).isEqualTo(9);   // whole values in any numeric type are accepted
    }

    @Test
    void aBlankAnswerToARequiredTextQuestionIsMissing() {
        var def = m("protocol", "P", "version", "1", "sections", List.of(m("questions", List.of(m("id", "comment", "text", "Comment", "type", "text", "required", true)))));
        var rule = SpecialtyRules.ALL.get("cap_synoptic");
        for (String blank : List.of("", "   ", "\t\n")) {
            var r = rule.evaluate(m("checklistCode", "t", "answers", m("comment", blank)), new Params(Map.of(), def));
            assertThat(r.band()).isEqualTo("incomplete");
            assertThat(r.flags()).containsExactly("missing_required:comment");                    // flagged, so the review needs a note
            assertThat(r.score().intValue()).isZero();
        }
        assertThat(rule.evaluate(m("checklistCode", "t", "answers", m("comment", "seen")), new Params(Map.of(), def)).band()).isEqualTo("complete");
    }

    // ---- service on PostgreSQL -----------------------------------------------------------------------------------------------------
    @Test
    void parametersConfigIdempotencyRolesFacilityReviewAndRls() {
        var admin = ctx("ten_s1", "admin");
        var clin = ctx("ten_s1", "clinician");
        var good = m("heartRateBpm", 60, "prMs", 160, "qrsMs", 90, "qtMs", 400, "sex", "male");
        var in = new SpecialtyPackService.AssessmentInput("f1", "ecg_intervals", "patient-7", good);
        String mod = "procedure_diagnostics";

        assertThat(fail(() -> svc.record(clin, mod, in, "k-0"))).isEqualTo(Kind.STATE_CONFLICT);                      // clinic ranges not configured yet: refused, never guessed
        assertThat(fail(() -> svc.configure(clin, mod, "ecg_intervals", 0L, ECG))).isEqualTo(Kind.FORBIDDEN);          // admin only
        assertThat(fail(() -> svc.configure(admin, mod, "ecg_intervals", null, ECG))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.configure(admin, mod, "ecg_intervals", 0L, Map.of("bogus", "1")))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.configure(admin, mod, "ecg_intervals", 0L, Map.of("prMaxMs", "long")))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.configure(admin, "dental", "ecg_intervals", 0L, ECG))).isEqualTo(Kind.INVALID);       // rule of another module
        RuleConfig c1 = svc.configure(admin, mod, "ecg_intervals", 0L, ECG);
        assertThat(c1.version()).isEqualTo(1);
        assertThat(fail(() -> svc.configure(admin, mod, "ecg_intervals", 0L, Map.of("prMaxMs", "210")))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(svc.configure(admin, mod, "ecg_intervals", 1L, Map.of("prMaxMs", "210")).version()).isEqualTo(2);

        Assessment a = svc.record(clin, mod, in, "k-1");
        assertThat(a.status()).isEqualTo(Status.RECORDED);
        assertThat(a.band()).isEqualTo("within_clinic_ranges");
        assertThat(a.paramsUsed()).containsEntry("prMaxMs", "210").containsEntry("qtcFormula", "bazett");               // the parameters in force are stored with the result
        assertThat(a.ruleEdition()).isNotBlank();
        assertThat(svc.record(clin, mod, in, "k-1").id()).isEqualTo(a.id());                                           // idempotent replay
        var reordered = new java.util.LinkedHashMap<String, Object>();                                             // the same JSON with the keys in another order is the same request
        for (String k : List.of("sex", "qtMs", "qrsMs", "prMs", "heartRateBpm")) reordered.put(k, good.get(k));
        assertThat(svc.record(clin, mod, new SpecialtyPackService.AssessmentInput("f1", "ecg_intervals", "patient-7", reordered), "k-1").id()).isEqualTo(a.id());
        var changed = new HashMap<>(good); changed.put("qtMs", 410);
        assertThat(fail(() -> svc.record(clin, mod, new SpecialtyPackService.AssessmentInput("f1", "ecg_intervals", "patient-7", changed), "k-1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.record(clin, mod, in, null))).isEqualTo(Kind.INVALID);                               // Idempotency-Key required
        assertThat(fail(() -> svc.record(clin, mod, new SpecialtyPackService.AssessmentInput("f1", "no_such_rule", null, Map.of()), "k-2"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.record(ctx("ten_s1", "patient"), mod, in, "k-3"))).isEqualTo(Kind.FORBIDDEN);        // role before body
        assertThat(fail(() -> svc.record(ctx("ten_s1", "patient"), mod, null, "k-3"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.record(clin, mod, new SpecialtyPackService.AssessmentInput("f-other", "ecg_intervals", null, good), "k-4"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(svc.standards(clin, mod).rules()).hasSize(2);
        assertThat(svc.standards(clin, mod).configs()).hasSize(1);
        assertThat(svc.standards(clin, mod).checklists()).isEmpty();
        assertThat(fail(() -> svc.standards(ctx("ten_s1", "patient"), mod))).isEqualTo(Kind.FORBIDDEN);

        // a flagged assessment needs a note on review; review is once; If-Match is required and checked
        var slow = new HashMap<>(good); slow.put("heartRateBpm", 45);
        Assessment bad = svc.record(clin, mod, new SpecialtyPackService.AssessmentInput("f1", "ecg_intervals", null, slow), "k-5");
        assertThat(bad.flags()).containsExactly("heart_rate_below_clinic_range");
        assertThat(fail(() -> svc.review(clin, mod, bad.id(), null, "x"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.review(clin, mod, bad.id(), 99L, "x"))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(fail(() -> svc.review(clin, mod, bad.id(), bad.version(), null))).isEqualTo(Kind.INVALID);
        Assessment done = svc.review(clin, mod, bad.id(), bad.version(), "athlete, confirmed");
        assertThat(done.status()).isEqualTo(Status.REVIEWED);
        assertThat(done.reviewedBy()).isEqualTo(clin.actorId());
        assertThat(fail(() -> svc.review(clin, mod, bad.id(), done.version(), "again"))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(fail(() -> svc.get(clin, "dental", a.id()))).isEqualTo(Kind.NOT_FOUND);                             // an assessment belongs to its module

        // rules without clinic parameters need none; typed validation maps to 400
        var gcs = svc.record(clin, "neurology", new SpecialtyPackService.AssessmentInput("f1", "glasgow_coma_scale", "patient-9", m("eye", 2, "verbal", 2, "motor", 4)), "k-6");
        assertThat(gcs.band()).isEqualTo("severe");
        assertThat(gcs.score().intValue()).isEqualTo(8);
        assertThat(fail(() -> svc.record(clin, "neurology", new SpecialtyPackService.AssessmentInput("f1", "glasgow_coma_scale", null, m("eye", 9, "verbal", 2, "motor", 4)), "k-7"))).isEqualTo(Kind.INVALID);

        // RLS: the other tenant sees nothing and cannot read it
        var other = ctx("ten_s2", "clinician");
        assertThat(fail(() -> svc.get(other, mod, a.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.list(other, mod, null, null, null, 50).items()).isEmpty();
        assertThat(svc.standards(other, mod).configs()).isEmpty();
        assertThat(svc.list(clin, mod, null, null, null, 50).items()).extracting(Assessment::id).contains(a.id(), bad.id());
    }

    @Test
    void capChecklistImportVersionsAndSynopticReports() {
        var admin = ctx("ten_s1", "admin");
        var clin = ctx("ten_s1", "clinician");
        String mod = "anatomic_pathology";
        var in = new SpecialtyPackService.AssessmentInput("f1", "cap_synoptic", "case-1", m("checklistCode", "breast_test", "answers", m("procedure", "Mastectomy", "size", 20)));

        assertThat(fail(() -> svc.record(clin, mod, in, "c-0"))).isEqualTo(Kind.STATE_CONFLICT);                       // checklist not imported by the clinic
        assertThat(fail(() -> svc.importChecklist(clin, "breast_test", 0L, checklist()))).isEqualTo(Kind.FORBIDDEN);   // admin only
        assertThat(fail(() -> svc.importChecklist(admin, "breast_test", null, checklist()))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.importChecklist(admin, "Bad Code", 0L, checklist()))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.importChecklist(admin, "breast_test", 0L, m("protocol", "P")))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.importChecklist(admin, "breast_test", 0L, null))).isEqualTo(Kind.INVALID);
        Checklist v1 = svc.importChecklist(admin, "breast_test", 0L, checklist());
        assertThat(v1.version()).isEqualTo(1);
        assertThat(v1.protocolVersion()).isEqualTo("1.0.0.0");
        assertThat(fail(() -> svc.importChecklist(admin, "breast_test", 0L, checklist()))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(svc.standards(clin, mod).checklists()).extracting(Checklist::code).containsExactly("breast_test");

        Assessment rep = svc.record(clin, mod, in, "c-1");
        assertThat(rep.band()).isEqualTo("incomplete");                                                                // margins are required after a mastectomy
        assertThat(rep.flags()).containsExactly("missing_required:margins");
        assertThat(rep.ruleEdition()).isEqualTo("CAP checklist Test Protocol 1.0.0.0");
        assertThat(rep.paramsUsed()).containsEntry("checklistCode", "breast_test").containsEntry("checklistVersion", "1.0.0.0");
        assertThat(fail(() -> svc.review(clin, mod, rep.id(), rep.version(), null))).isEqualTo(Kind.INVALID);          // flagged: a note is required

        var answersA = new java.util.LinkedHashMap<String, Object>(); answersA.put("size", 20); answersA.put("procedure", "Mastectomy");   // nested answers in another key order: still a replay, not a 409
        var inputsA = new java.util.LinkedHashMap<String, Object>(); inputsA.put("answers", answersA); inputsA.put("checklistCode", "breast_test");
        var answersB = new java.util.LinkedHashMap<String, Object>(); answersB.put("procedure", "Mastectomy"); answersB.put("size", 20);
        var inputsB = new java.util.LinkedHashMap<String, Object>(); inputsB.put("checklistCode", "breast_test"); inputsB.put("answers", answersB);
        assertThat(svc.record(clin, mod, new SpecialtyPackService.AssessmentInput("f1", "cap_synoptic", "case-1", inputsA), "c-1").id()).isEqualTo(rep.id());
        assertThat(svc.record(clin, mod, new SpecialtyPackService.AssessmentInput("f1", "cap_synoptic", "case-1", inputsB), "c-1").id()).isEqualTo(rep.id());
        assertThat(fail(() -> svc.review(clin, mod, rep.id(), rep.version(), "   "))).isEqualTo(Kind.INVALID);         // a blank note is no note

        // a re-import keeps the earlier report on the version it was validated against
        var v2def = checklist(); v2def.put("version", "2.0.0.0");
        assertThat(svc.importChecklist(admin, "breast_test", 1L, v2def).version()).isEqualTo(2);
        assertThat(svc.get(clin, mod, rep.id()).ruleEdition()).isEqualTo("CAP checklist Test Protocol 1.0.0.0");
        Assessment rep2 = svc.record(clin, mod, new SpecialtyPackService.AssessmentInput("f1", "cap_synoptic", "case-2", m("checklistCode", "breast_test", "answers", m("procedure", "Lumpectomy", "size", 8))), "c-2");
        assertThat(rep2.band()).isEqualTo("complete");
        assertThat(rep2.ruleEdition()).isEqualTo("CAP checklist Test Protocol 2.0.0.0");
        assertThat(fail(() -> svc.record(clin, mod, new SpecialtyPackService.AssessmentInput("f1", "cap_synoptic", null, m("checklistCode", "breast_test", "answers", m("procedure", "Biopsy"))), "c-3"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.record(clin, mod, new SpecialtyPackService.AssessmentInput("f1", "cap_synoptic", null, m("answers", m())), "c-4"))).isEqualTo(Kind.INVALID);     // checklistCode required

        // another tenant does not see the checklist
        var other = ctx("ten_s2", "clinician");
        assertThat(svc.standards(other, mod).checklists()).isEmpty();
        assertThat(fail(() -> svc.record(other, mod, in, "c-5"))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(svc.standards(clin, "dental").checklists()).isEmpty();
    }
}
