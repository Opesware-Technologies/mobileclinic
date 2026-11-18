package com.opeshealth.operations_pack;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.operations_pack.application.OperationsPackService;
import com.opeshealth.operations_pack.domain.OperationsPack;
import com.opeshealth.operations_pack.domain.OperationsPack.*;
import com.opeshealth.operations_pack.domain.OperationsRules;
import com.opeshealth.operations_pack.domain.OperationsRules.Params;
import com.opeshealth.operations_pack.infrastructure.JdbcOperationsPackRepository;
import com.opeshealth.operations_pack.infrastructure.OutboxOperationsPackEvents;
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

/** Standards-based typed depth of modules 60-69, 72, 73, 75 (D5400): golden vectors of the published rules (pure), then roles, clinic parameters, idempotency, If-Match, facility scope and RLS on real PostgreSQL as the NOBYPASSRLS role. */
class OperationsPackTest {
    private static EmbeddedPostgres pg;
    private static OperationsPackService svc;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(OperationsPackTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE m_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_o1','O1'),('ten_o2','O2')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("m_login", "postgres"), "m_login", "x");
        JdbcTemplate app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        svc = new OperationsPackService(tx, new JdbcOperationsPackRepository(app), new OutboxOperationsPackEvents(app), new JdbcIdempotencyKeys(app), Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("f1"), "u-" + role + "-" + tenant, Set.of(role), false); }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static Evaluation e(String code, Map<String, Object> in, Map<String, String> p) { return OperationsRules.ALL.get(code).evaluate(in, new Params(p)); }

    private static Map<String, Object> m(Object... kv) {
        Map<String, Object> r = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) r.put((String) kv[i], kv[i + 1]);
        return r;
    }

    // ---- golden vectors ---------------------------------------------------------------------------------------------------------
    @Test
    void cssdSteamCycleChecksClinicParametersAndIndicators() {
        var p = Map.of("minHoldTempC", "134", "minHoldMinutes", "3", "maxTempBandC", "3", "requireBiologicalBeforeRelease", "1");
        var ok = m("holdTempC", 134, "holdMinutes", 3.5, "peakTempC", 136, "bowieDick", "pass", "chemicalIndicator", "pass", "biologicalIndicator", "pass");
        assertThat(e("cssd_steam_cycle", ok, p).band()).isEqualTo("release");
        var pending = new HashMap<>(ok); pending.put("biologicalIndicator", "not_done");
        assertThat(e("cssd_steam_cycle", pending, p).band()).isEqualTo("hold_pending_biological_result");
        assertThat(e("cssd_steam_cycle", pending, Map.of("minHoldTempC", "134", "minHoldMinutes", "3", "maxTempBandC", "3", "requireBiologicalBeforeRelease", "0")).band()).isEqualTo("release");
        var low = new HashMap<>(ok); low.put("holdTempC", 132); low.put("holdMinutes", 2);
        assertThat(e("cssd_steam_cycle", low, p).flags()).contains("hold_temperature_below_minimum", "hold_time_below_minimum");
        var hot = new HashMap<>(ok); hot.put("peakTempC", 138);
        assertThat(e("cssd_steam_cycle", hot, p).flags()).containsExactly("temperature_above_permitted_band");
        var bi = new HashMap<>(ok); bi.put("biologicalIndicator", "fail");
        assertThat(e("cssd_steam_cycle", bi, p).band()).isEqualTo("reject");
        Assertions.assertThrows(NotConfigured.class, () -> e("cssd_steam_cycle", ok, Map.of("minHoldTempC", "134")));        // no built-in default
    }

    @Test
    void medicalWasteFollowsWhoCategoriesWithClinicColours() {
        Map<String, String> p = new HashMap<>();
        for (String c : List.of("infectious", "sharps", "general")) p.put("colour_" + c, c.equals("sharps") ? "yellow" : c.equals("infectious") ? "red" : "black");
        assertThat(e("who_waste_segregation", m("wasteCategory", "sharps", "containerType", "puncture_resistant_container", "containerColour", "Yellow", "weightKg", 2, "sealedAndLabelled", true, "mixedWithOtherCategory", false), p).band()).isEqualTo("compliant");
        var bad = e("who_waste_segregation", m("wasteCategory", "sharps", "containerType", "plastic_bag", "containerColour", "red", "weightKg", 2, "sealedAndLabelled", false, "mixedWithOtherCategory", true), p);
        assertThat(bad.band()).isEqualTo("non_compliant");
        assertThat(bad.flags()).contains("container_type_not_suitable_for_category", "container_colour_differs_from_clinic_scheme", "not_sealed_or_labelled", "segregation_at_source_failed");
        Assertions.assertThrows(NotConfigured.class, () -> e("who_waste_segregation", m("wasteCategory", "chemical", "containerType", "rigid_leakproof_container", "containerColour", "brown", "weightKg", 1, "sealedAndLabelled", true, "mixedWithOtherCategory", false), p));
    }

    @Test
    void nhsnClabsiAndCautiDefinitions() {
        var p = Map.of("minHospitalDay", "3", "minLineDaysExclusive", "2", "commensalMinOccasions", "2", "feverThresholdCelsius", "38.0");
        var base = m("admissionDate", "2026-01-01", "eventDate", "2026-01-10", "centralLineInsertDate", "2026-01-05", "organismKind", "recognised_pathogen", "positiveBloodCultureOccasions", 1, "secondaryToOtherSite", false);
        var r = e("nhsn_clabsi", base, p);
        assertThat(r.band()).isEqualTo("meets_clabsi_definition");
        assertThat(r.score().intValue()).isEqualTo(6);                                                        // line days 5..10 inclusive
        var commensal = new HashMap<>(base); commensal.put("organismKind", "common_commensal"); commensal.put("positiveBloodCultureOccasions", 2);
        assertThat(e("nhsn_clabsi", commensal, p).flags()).contains("lcbi_criteria_not_met");                  // needs fever > 38.0, chills or hypotension
        commensal.put("feverCelsius", 38.0);
        assertThat(e("nhsn_clabsi", commensal, p).band()).isEqualTo("does_not_meet_definition");              // strictly greater than
        commensal.put("feverCelsius", 38.1);
        assertThat(e("nhsn_clabsi", commensal, p).band()).isEqualTo("meets_clabsi_definition");
        var early = new HashMap<>(base); early.put("eventDate", "2026-01-02"); early.put("centralLineInsertDate", "2025-12-30");
        assertThat(e("nhsn_clabsi", early, p).flags()).contains("present_on_admission_not_hai");
        var sec = new HashMap<>(base); sec.put("secondaryToOtherSite", true);
        assertThat(e("nhsn_clabsi", sec, p).flags()).contains("secondary_bsi_attributed_to_other_site");
        var removed = new HashMap<>(base); removed.put("centralLineRemoveDate", "2026-01-07");
        assertThat(e("nhsn_clabsi", removed, p).flags()).contains("central_line_eligibility_not_met");         // not in place on the event date or the day before

        var cp = Map.of("minHospitalDay", "3", "minCatheterDaysExclusive", "2", "minCfuPerMl", "100000", "maxOrganismSpecies", "2", "feverThresholdCelsius", "38.0");
        var cauti = m("admissionDate", "2026-01-01", "eventDate", "2026-01-10", "catheterInsertDate", "2026-01-06", "urineCultureCfuPerMl", 150000, "organismSpeciesCount", 1, "feverCelsius", 38.5);
        assertThat(e("nhsn_cauti", cauti, cp).band()).isEqualTo("meets_cauti_definition");
        var lowCfu = new HashMap<>(cauti); lowCfu.put("urineCultureCfuPerMl", 99999);
        assertThat(e("nhsn_cauti", lowCfu, cp).flags()).contains("urine_culture_criterion_not_met");
        var urg = new HashMap<>(cauti); urg.remove("feverCelsius"); urg.put("urgency", true);
        assertThat(e("nhsn_cauti", urg, cp).flags()).contains("no_qualifying_sign_or_symptom");              // urgency counts only when the catheter is out
        urg.put("catheterRemoveDate", "2026-01-10");
        assertThat(e("nhsn_cauti", urg, cp).band()).isEqualTo("meets_cauti_definition");
    }

    @Test
    void remainingRulesComputeFromClinicParameters() {
        assertThat(e("mortuary_custody_transfer", m("caseRef", "c1", "purpose", "release_to_family", "fromParty", "mortuary", "toParty", "family", "identifiersChecked", 2, "tagMatchesRecord", true, "sealIntact", true,
                "secondVerifier", "nurse b", "releaseAuthorityRef", "perm-1"), Map.of("minIdentifiersChecked", "2", "requireSecondVerifier", "1")).band()).isEqualTo("custody_verified");
        assertThat(e("mortuary_custody_transfer", m("caseRef", "c1", "purpose", "release_to_family", "fromParty", "a", "toParty", "b", "identifiersChecked", 1, "tagMatchesRecord", true, "sealIntact", false),
                Map.of("minIdentifiersChecked", "2", "requireSecondVerifier", "1")).flags()).contains("identifiers_checked_below_clinic_minimum", "seal_not_intact", "independent_second_verifier_missing", "release_authority_missing");
        assertThat(e("linen_thermal_disinfection", m("loadKind", "infected", "washTempC", 71, "holdMinutes", 3), Map.of("minWashTempC", "71", "minHoldMinutes", "3")).band()).isEqualTo("disinfected");
        assertThat(e("linen_thermal_disinfection", m("loadKind", "infected", "washTempC", 60, "holdMinutes", 3), Map.of("minWashTempC", "71", "minHoldMinutes", "3")).band()).isEqualTo("not_disinfected_rewash");
        assertThat(e("terminal_clean_verification", m("areaKind", "ward", "highTouchSurfacesTotal", 10, "highTouchSurfacesCleaned", 9), Map.of("minCleanedPercent", "100", "maxAtpRlu", "250")).band()).isEqualTo("re_clean_required");
        assertThat(e("food_holding_temperature", m("holdKind", "hot", "probeTempC", 70, "minutesOutsideRange", 0), Map.of("minHotHoldTempC", "63", "maxColdHoldTempC", "5", "maxMinutesOutsideRange", "120")).band()).isEqualTo("within_critical_limit");
        assertThat(e("food_holding_temperature", m("holdKind", "cold", "probeTempC", 9, "minutesOutsideRange", 200), Map.of("minHotHoldTempC", "63", "maxColdHoldTempC", "5", "maxMinutesOutsideRange", "120")).band()).isEqualTo("discard");
        var tp = Map.of("minEscorts_independent", "0", "minEscorts_assisted", "1", "minEscorts_bedbound", "2", "minEscorts_critical", "2");
        assertThat(e("transport_escort_requirement", m("dependency", "critical", "oxygenInUse", true, "monitoringApplied", false, "escortsAssigned", 2), tp).flags()).containsExactly("monitoring_required_for_critical_patient");
        assertThat(e("ambulance_readiness_check", m("oxygenCylinderBar", 150, "daysSinceService", 10, "kmSinceService", 4000, "defibrillatorChecked", true, "fuelPercent", 60),
                Map.of("minOxygenBar", "100", "maxDaysSinceService", "90", "maxKmSinceService", "10000", "minFuelPercent", "25")).band()).isEqualTo("ready");
        var vp = Map.of("maxVisitorsAtBedside", "2", "visitingStart", "14:00", "visitingEnd", "18:00", "requirePpeInIsolation", "1");
        assertThat(e("visitor_access_check", m("arrivalTime", "19:00", "visitorsAtBedside", 3, "idVerified", false, "isolationPrecautions", true, "ppeIssued", false), vp).flags())
                .containsExactly("outside_visiting_hours", "visitor_limit_exceeded", "identity_not_verified", "ppe_required_for_isolation");
        assertThat(e("facility_environment_reading", m("readingKind", "hot_water_c", "measuredValue", 50), Map.of("hotWaterMinC", "55")).band()).isEqualTo("out_of_limit");
        assertThat(e("training_currency", m("courseCode", "ipc-basic", "completedOn", "2025-01-15", "checkedOn", "2026-01-16"), Map.of("validityMonths", "12")).band()).isEqualTo("expired");
        assertThat(e("duty_hours_compliance", m("hoursWeek1", 80, "hoursWeek2", 80, "hoursWeek3", 80, "hoursWeek4", 81, "daysFreeOfDuty", 4), Map.of("maxAverageWeeklyHours", "80", "minDaysFreeInFourWeeks", "4")).band()).isEqualTo("non_compliant");
    }

    @Test
    void everyModuleHasARuleCitingItsStandardAndRejectsBadInput() {
        for (String module : List.of("cssd", "housekeeping", "dietary_food_services", "linen_laundry", "medical_waste", "mortuary", "patient_transport", "ambulance_fleet", "visitor_security", "facility_preparedness",
                "staff_learning", "medical_education", "infection_control")) assertThat(OperationsRules.forModule(module)).as(module).isNotEmpty();
        for (var d : OperationsRules.ALL.values()) {
            assertThat(d.rule().standard()).isNotBlank();
            assertThat(d.rule().edition()).isNotBlank();
            assertThat(d.rule().citation()).isNotBlank();
            Assertions.assertThrows(IllegalArgumentException.class, () -> d.evaluate(Map.of("not_an_input", 1), new Params(Map.of())));
            Assertions.assertThrows(IllegalArgumentException.class, () -> d.evaluate(Map.of(), new Params(Map.of())));
        }
        assertThat(OperationsPack.VERIFICATION_BANNER).startsWith("verification required");
    }

    // ---- service on PostgreSQL -----------------------------------------------------------------------------------------------------
    @Test
    void parametersConfigIdempotencyRolesFacilityReviewAndRls() {
        var admin = ctx("ten_o1", "admin");
        var clin = ctx("ten_o1", "clinician");
        var in = new OperationsPackService.AssessmentInput("f1", "linen_thermal_disinfection", "load-7", m("loadKind", "infected", "washTempC", 71, "holdMinutes", 3));

        assertThat(fail(() -> svc.record(clin, "linen_laundry", in, "k-0"))).isEqualTo(Kind.STATE_CONFLICT);                // clinic parameters not configured yet: refused, never guessed
        assertThat(fail(() -> svc.configure(clin, "linen_laundry", "linen_thermal_disinfection", 0L, Map.of("minWashTempC", "71", "minHoldMinutes", "3")))).isEqualTo(Kind.FORBIDDEN);   // admin only
        assertThat(fail(() -> svc.configure(admin, "linen_laundry", "linen_thermal_disinfection", null, Map.of("minWashTempC", "71")))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.configure(admin, "linen_laundry", "linen_thermal_disinfection", 0L, Map.of("bogus", "1")))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.configure(admin, "linen_laundry", "linen_thermal_disinfection", 0L, Map.of("minWashTempC", "hot")))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.configure(admin, "cssd", "linen_thermal_disinfection", 0L, Map.of("minWashTempC", "71")))).isEqualTo(Kind.INVALID);   // rule of another module
        RuleConfig c1 = svc.configure(admin, "linen_laundry", "linen_thermal_disinfection", 0L, Map.of("minWashTempC", "71", "minHoldMinutes", "3"));
        assertThat(c1.version()).isEqualTo(1);
        assertThat(fail(() -> svc.configure(admin, "linen_laundry", "linen_thermal_disinfection", 0L, Map.of("minHoldMinutes", "5")))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(svc.configure(admin, "linen_laundry", "linen_thermal_disinfection", 1L, Map.of("minHoldMinutes", "3")).version()).isEqualTo(2);

        Assessment a = svc.record(clin, "linen_laundry", in, "k-1");
        assertThat(a.status()).isEqualTo(Status.RECORDED);
        assertThat(a.band()).isEqualTo("disinfected");
        assertThat(a.paramsUsed()).containsEntry("minWashTempC", "71");                                                   // the parameters in force are stored with the result
        assertThat(a.ruleEdition()).isNotBlank();
        assertThat(svc.record(clin, "linen_laundry", in, "k-1").id()).isEqualTo(a.id());                                    // idempotent replay
        assertThat(fail(() -> svc.record(clin, "linen_laundry", new OperationsPackService.AssessmentInput("f1", "linen_thermal_disinfection", "load-7", m("loadKind", "infected", "washTempC", 80, "holdMinutes", 3)), "k-1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> svc.record(clin, "linen_laundry", in, null))).isEqualTo(Kind.INVALID);                        // Idempotency-Key required
        assertThat(fail(() -> svc.record(clin, "linen_laundry", new OperationsPackService.AssessmentInput("f1", "no_such_rule", null, Map.of()), "k-2"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.record(ctx("ten_o1", "patient"), "linen_laundry", in, "k-3"))).isEqualTo(Kind.FORBIDDEN);   // role before body
        assertThat(fail(() -> svc.record(ctx("ten_o1", "patient"), "linen_laundry", null, "k-3"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.record(clin, "linen_laundry", new OperationsPackService.AssessmentInput("f-other", "linen_thermal_disinfection", null, in.inputs()), "k-4"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(svc.standards(clin, "linen_laundry").rules()).hasSize(1);
        assertThat(svc.standards(clin, "linen_laundry").configs()).hasSize(1);
        assertThat(fail(() -> svc.standards(ctx("ten_o1", "patient"), "linen_laundry"))).isEqualTo(Kind.FORBIDDEN);

        // a flagged assessment needs a note on review; review is once; If-Match is required and checked
        Assessment bad = svc.record(clin, "linen_laundry", new OperationsPackService.AssessmentInput("f1", "linen_thermal_disinfection", null, m("loadKind", "soiled", "washTempC", 40, "holdMinutes", 3)), "k-5");
        assertThat(bad.flags()).isNotEmpty();
        assertThat(fail(() -> svc.review(clin, "linen_laundry", bad.id(), null, "x"))).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> svc.review(clin, "linen_laundry", bad.id(), 99L, "x"))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(fail(() -> svc.review(clin, "linen_laundry", bad.id(), bad.version(), null))).isEqualTo(Kind.INVALID);
        Assessment done = svc.review(clin, "linen_laundry", bad.id(), bad.version(), "re-washed");
        assertThat(done.status()).isEqualTo(Status.REVIEWED);
        assertThat(done.reviewedBy()).isEqualTo(clin.actorId());
        assertThat(fail(() -> svc.review(clin, "linen_laundry", bad.id(), done.version(), "again"))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(fail(() -> svc.get(clin, "cssd", a.id()))).isEqualTo(Kind.NOT_FOUND);                                    // an assessment belongs to its module

        // RLS: the other tenant sees nothing and cannot read it
        var other = ctx("ten_o2", "clinician");
        assertThat(fail(() -> svc.get(other, "linen_laundry", a.id()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.list(other, "linen_laundry", null, null, null, 50).items()).isEmpty();
        assertThat(svc.standards(other, "linen_laundry").configs()).isEmpty();
        assertThat(svc.list(clin, "linen_laundry", null, null, null, 50).items()).extracting(Assessment::id).contains(a.id(), bad.id());
    }
}
