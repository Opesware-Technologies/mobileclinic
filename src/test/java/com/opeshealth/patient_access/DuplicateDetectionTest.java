package com.opeshealth.patient_access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.DuplicateRepository.Candidate;
import com.opeshealth.patient_access.application.DuplicateService;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.DuplicateMatcher;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcDuplicateRepository;
import com.opeshealth.patient_access.infrastructure.JdbcIdempotencyStore;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Duplicate detection and merge-request records: golden parity, RLS isolation, facility scope, roles, separation of duties, idempotency, append-only, no data movement. */
class DuplicateDetectionTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static JdbcTemplate admin_;   // owner connection: bypasses RLS, used only to assert on the raw tables
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static DuplicateService dup;
    private static String p1, p2, p3, p4, q1, q2, r1, r2, r3, r4;

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(DuplicateDetectionTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE dup_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_d1','D1'),('ten_d2','D2'),('ten_d3','D3')");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("dup_login", "postgres"), "dup_login", "x");
        app = new JdbcTemplate(ds);
        admin_ = new JdbcTemplate(pg.getPostgresDatabase());
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var idem = new JdbcIdempotencyStore(app);
        var pr = new JdbcPatientRepository(app);
        patients = new PatientService(tx, pr, new OutboxPatientEvents(app), ClinicNumberFormat.legacy(Clock.systemUTC()), Clock.systemUTC(), idem);
        dup = new DuplicateService(tx, new JdbcDuplicateRepository(app), pr, idem, Clock.systemUTC());
        TenantContext a1 = ctx("ten_d1", "setup", "admin", "*");
        p1 = reg(a1, "fac_a", "INS-1", "+237600000001");
        p2 = reg(a1, "fac_a", "INS-1", "+237600000002");
        p3 = reg(a1, "fac_b", null, "+237600000001");
        p4 = reg(a1, "fac_a", "INS-9", "+237600000009");
        TenantContext a2 = ctx("ten_d2", "setup", "admin", "*");
        q1 = reg(a2, "fac_a", null, "+237600000001");
        q2 = reg(a2, "fac_a", null, "+237600000001");
        TenantContext a3 = ctx("ten_d3", "setup", "admin", "*");
        r1 = reg(a3, "fac_a", "INS-5", "+237600000051");
        r2 = reg(a3, "fac_a", "INS-5", "+237600000052");
        r3 = reg(a3, "fac_a", null, "+237600000077");
        r4 = reg(a3, "fac_b", null, "+237600000077");
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx(String tenant, String actor, String role, String... facilities) {
        return new TenantContext(tenant, Set.of(facilities), actor, Set.of(role), false);
    }

    private static String reg(TenantContext c, String facility, String nhid, String phone) {
        return patients.register(c, facility, new Patient(null, facility, null, nhid, "Name " + phone + nhid, 30, Patient.Gender.FEMALE, phone, "V", null, null, null, null,
                List.of(), List.of(), null, null, 0)).id();
    }

    private static Set<String> pairs(List<Candidate> cs) {
        Set<String> out = new java.util.TreeSet<>();
        for (Candidate c : cs) out.add(c.a().id() + "+" + c.b().id() + ":" + String.join(",", c.matchedFields()));
        return out;
    }

    // ---- golden parity with the TypeScript rule ----------------------------------------------------------------------------

    private static JsonNode golden() throws Exception {
        try (var in = DuplicateDetectionTest.class.getResourceAsStream("/golden/mpi-duplicate-vectors.json")) {
            assertThat(in).isNotNull();
            return JsonMapper.builder().build().readTree(in);
        }
    }

    private static String s(JsonNode n) { return n.isNull() ? null : n.asString(); }

    @Test
    void matcherAgreesWithEveryTypeScriptGoldenVector() throws Exception {
        int n = 0, trues = 0;
        for (JsonNode v : golden().get("vectors")) {
            n++;
            boolean got = DuplicateMatcher.matches(s(v.get("a").get("nationalHealthId")), s(v.get("a").get("phone")), s(v.get("b").get("nationalHealthId")), s(v.get("b").get("phone")));
            assertThat(got).as(v.toString()).isEqualTo(v.get("match").asBoolean());
            if (got) trues++;
        }
        assertThat(n).isEqualTo(576);
        assertThat(trues).isBetween(1, n - 1);
    }

    /** Mutation check: plausible wrong rules MUST disagree with the golden vectors, so the parity test above has teeth. */
    @Test
    void mutatedRulesAreCaughtByTheGoldenVectors() throws Exception {
        java.util.function.BiFunction<JsonNode, Integer, Boolean> rule = (v, m) -> {
            String an = s(v.get("a").get("nationalHealthId")), ap = s(v.get("a").get("phone")), bn = s(v.get("b").get("nationalHealthId")), bp = s(v.get("b").get("phone"));
            boolean nh = an != null && !an.isEmpty() && an.equals(bn);
            return switch (m) {
                case 0 -> nh && ap.equals(bp);                                  // AND instead of OR
                case 1 -> nh;                                                   // phone dropped
                case 2 -> ap.equals(bp);                                        // national id dropped
                case 3 -> (an != null && an.equalsIgnoreCase(bn)) || ap.equals(bp);   // case-insensitive id
                case 4 -> nh || ap.replace(" ", "").equals(bp.replace(" ", ""));      // phone normalised
                default -> (an != null && an.trim().equals(bn == null ? null : bn.trim()) && !an.isBlank()) || ap.equals(bp);   // id trimmed
            };
        };
        for (int m = 0; m < 6; m++) {
            int mm = m, diff = 0;
            for (JsonNode v : golden().get("vectors")) if (rule.apply(v, mm) != v.get("match").asBoolean()) diff++;
            assertThat(diff).as("mutation " + m + " must be detected").isPositive();
        }
    }

    @Test
    void blankPhoneNeverMatchesUnlikeTheTypeScript() {
        assertThat(DuplicateMatcher.matches(null, "", null, "")).isFalse();
        assertThat(DuplicateMatcher.matches("", "+1", "", "+2")).isFalse();
    }

    // ---- detection: scope, isolation, roles ----------------------------------------------------------------------------------

    @Test
    void detectionFindsExactlyTheMatchingPairsWithTheMatchedFieldsAndNothingFromOtherTenants() {
        var page = dup.candidates(ctx("ten_d1", "u1", "admin", "*"), null, 50);
        String lo13 = p1.compareTo(p3) < 0 ? p1 + "+" + p3 : p3 + "+" + p1;
        String lo12 = p1.compareTo(p2) < 0 ? p1 + "+" + p2 : p2 + "+" + p1;
        assertThat(pairs(page.items())).containsExactlyInAnyOrder(lo12 + ":nationalHealthId", lo13 + ":phone");
        assertThat(pairs(page.items()).toString()).doesNotContain(q1).doesNotContain(q2).doesNotContain(p4);
        assertThat(pairs(dup.candidates(ctx("ten_d2", "u2", "clinician", "*"), null, 50).items())).hasSize(1).allMatch(x -> x.contains(q1) && x.endsWith(":phone"));
    }

    @Test
    void facilityScopeHidesPairsWithAnOutOfScopePatient() {
        var scoped = dup.candidates(ctx("ten_d1", "u3", "clinician", "fac_a"), null, 50);
        assertThat(pairs(scoped.items())).hasSize(1).allMatch(x -> x.endsWith("nationalHealthId"));
        assertThat(pairs(scoped.items()).toString()).doesNotContain(p3);
        assertThat(dup.candidates(ctx("ten_d1", "u4", "clinician", "fac_zzz"), null, 50).items()).isEmpty();
    }

    @Test
    void pagingWalksAllPairsOnce() {
        var c = ctx("ten_d1", "u5", "admin", "*");
        var first = dup.candidates(c, null, 1);
        assertThat(first.items()).hasSize(1);
        assertThat(first.nextCursor()).isNotNull();
        var second = dup.candidates(c, first.nextCursor(), 1);
        assertThat(second.items()).hasSize(1);
        assertThat(second.nextCursor()).isNull();
        assertThat(pairs(first.items())).doesNotContainAnyElementsOf(pairs(second.items()));
    }

    @Test
    void onlyAdminAndClinicianMayRead() {
        for (String role : new String[] {"nurse", "saas_admin", "pharmacist"}) {
            assertThatThrownBy(() -> dup.candidates(ctx("ten_d1", "u6", role, "*"), null, 10)).isInstanceOf(PatientAccessException.class)
                    .extracting(e -> ((PatientAccessException) e).kind()).isEqualTo(Kind.FORBIDDEN);
        }
    }

    // ---- merge requests ----------------------------------------------------------------------------------------------------

    /** Returns the id of the request for the pair, creating it when the tests that share the pair have not yet (tests run in any order). */
    private static String ensure(TenantContext c, String x, String y) {
        String lo = x.compareTo(y) < 0 ? x : y, hi = lo.equals(x) ? y : x;
        return admin_.query("select id from patient_access.merge_request where tenant_id=? and patient_a_id=? and patient_b_id=?", (rs, n) -> rs.getString(1), c.tenantId(), lo, hi)
                .stream().findFirst().orElseGet(() -> dup.requestMerge(c, lo, hi, "shared fixture", "fx-" + lo + hi).id());
    }

    private static Kind kind(Runnable r) {
        try { r.run(); } catch (PatientAccessException e) { return e.kind(); }
        return null;
    }

    @Test
    void requestIsRecordedPendingReviewIdempotentAndMovesNoData() {
        var clin = ctx("ten_d1", "clin-req", "clinician", "*");
        long before = admin_.queryForObject("select count(*) from patient_access.patient where tenant_id='ten_d1'", Long.class);
        long versionP1 = admin_.queryForObject("select version from patient_access.patient where tenant_id='ten_d1' and id=?", Long.class, p1);
        var r = dup.requestMerge(clin, p2, p1, "same person registered twice", "mr-key-1");   // order of ids does not matter
        assertThat(r.status()).isEqualTo("pending_review");
        assertThat(r.matchedFields()).containsExactly("nationalHealthId");
        assertThat(r.requestedBy()).isEqualTo("clin-req");
        assertThat(r.a().id().compareTo(r.b().id())).isNegative();
        var again = dup.requestMerge(clin, p1, p2, "same person registered twice", "mr-key-1");
        assertThat(again.id()).isEqualTo(r.id());
        assertThat(kind(() -> dup.requestMerge(clin, p1, p2, "another reason", "mr-key-1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(kind(() -> dup.requestMerge(clin, p1, p2, "same person registered twice", "mr-key-2"))).isEqualTo(Kind.INVALID);   // one request per pair
        assertThat(admin_.queryForObject("select count(*) from patient_access.merge_request where tenant_id='ten_d1' and patient_a_id in (?,?) and patient_b_id in (?,?)", Long.class, p1, p2, p1, p2)).isEqualTo(1L);
        // nothing merged, archived or changed
        assertThat(admin_.queryForObject("select count(*) from patient_access.patient where tenant_id='ten_d1'", Long.class)).isEqualTo(before);
        assertThat(admin_.queryForObject("select version from patient_access.patient where tenant_id='ten_d1' and id=?", Long.class, p1)).isEqualTo(versionP1);
        assertThat(admin_.queryForObject("select count(*) from patient_access.patient where tenant_id='ten_d1' and archived_at is not null", Long.class)).isZero();
        assertThat(admin_.queryForObject("select count(*) from platform.outbox_events where tenant_id='ten_d1' and event_type='patient_access.merge_request.created'", Long.class)).isPositive();
    }

    @Test
    void requestValidationRolesAndLeakage() {
        var clin = ctx("ten_d1", "clin-v", "clinician", "*");
        assertThat(kind(() -> dup.requestMerge(clin, p1, p4, "no match", "k-nomatch"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> dup.requestMerge(clin, p1, p1, "self", "k-self"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> dup.requestMerge(clin, p1, p3, " ", "k-blank"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> dup.requestMerge(clin, p1, p3, "x", null))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> dup.requestMerge(ctx("ten_d1", "n", "nurse", "*"), p1, p3, "x", "k-n"))).isEqualTo(Kind.FORBIDDEN);
        // facility scope: fac_a clinician cannot see p3 (fac_b), so the response is NOT_FOUND, not a leak of existence
        assertThat(kind(() -> dup.requestMerge(ctx("ten_d1", "scoped", "clinician", "fac_a"), p1, p3, "x", "k-scope"))).isEqualTo(Kind.NOT_FOUND);
        // another tenant cannot reference ten_d1 patients (RLS)
        assertThat(kind(() -> dup.requestMerge(ctx("ten_d2", "other", "admin", "*"), p1, p2, "x", "k-xt"))).isEqualTo(Kind.NOT_FOUND);
    }

    @Test
    void separationOfDutiesAndDecisionRecord() {
        var requester = ctx("ten_d1", "adm-req", "admin", "*");
        var r = dup.requestMerge(requester, p1, p3, "same phone, same person", "mr-key-sod");
        assertThat(kind(() -> dup.decide(requester, r.id(), true, "self approve"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(kind(() -> dup.decide(ctx("ten_d1", "clin-x", "clinician", "*"), r.id(), true, "n"))).isEqualTo(Kind.FORBIDDEN);
        assertThat(kind(() -> dup.decide(ctx("ten_d1", "adm-2", "admin", "*"), r.id(), true, " "))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> dup.decide(ctx("ten_d2", "adm-t2", "admin", "*"), r.id(), true, "x"))).isEqualTo(Kind.NOT_FOUND);
        assertThat(kind(() -> dup.decide(ctx("ten_d1", "adm-scoped", "admin", "fac_a"), r.id(), true, "x"))).isEqualTo(Kind.NOT_FOUND);   // p3 is in fac_b
        var decided = dup.decide(ctx("ten_d1", "adm-2", "admin", "*"), r.id(), true, "verified by phone call");
        assertThat(decided.status()).isEqualTo("approved");
        assertThat(decided.decidedBy()).isEqualTo("adm-2");
        assertThat(kind(() -> dup.decide(ctx("ten_d1", "adm-3", "admin", "*"), r.id(), false, "again"))).isEqualTo(Kind.INVALID);
        assertThat(dup.get(ctx("ten_d1", "adm-3", "admin", "*"), r.id()).status()).isEqualTo("approved");
        // an approval moves nothing
        assertThat(admin_.queryForObject("select count(*) from patient_access.patient where tenant_id='ten_d1' and archived_at is not null", Long.class)).isZero();
    }

    @Test
    void listIsScopedByTenantFacilityAndStatus() {
        var admin = ctx("ten_d3", "adm-l", "admin", "*");
        var scoped = ctx("ten_d3", "clin-l", "clinician", "fac_a");
        ensure(admin, r3, r4);   // cross-facility pair
        ensure(admin, r1, r2);     // same-facility pair
        var all = dup.list(admin, null, null, 50);
        assertThat(all).hasSizeGreaterThanOrEqualTo(2);
        var scopedRows = dup.list(scoped, null, null, 50);
        assertThat(scopedRows).isNotEmpty().allMatch(x -> !x.a().id().equals(r4) && !x.b().id().equals(r4));
        assertThat(scopedRows.size()).isLessThan(all.size());
        assertThat(dup.list(ctx("ten_d2", "t2", "admin", "*"), null, null, 50)).isEmpty();
        assertThat(dup.list(admin, "pending_review", null, 50)).allMatch(x -> x.status().equals("pending_review"));
        assertThat(kind(() -> dup.list(admin, "bogus", null, 50))).isEqualTo(Kind.INVALID);
    }

    // ---- database guarantees -------------------------------------------------------------------------------------------------

    @Test
    void requestsAndDecisionsAreAppendOnlyAndTheDatabaseEnforcesSeparationOfDuties() {
        var admin = ctx("ten_d3", "adm-db", "admin", "*");
        // r1/r2 may already be requested by the list test; use whichever request exists for the pair
        String id = ensure(admin, r1, r2);
        // the app role has no UPDATE/DELETE on requests
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("update patient_access.merge_request set reason='x' where tenant_id='ten_d3' and id=?", id)))
                .rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("delete from patient_access.merge_request where tenant_id='ten_d3' and id=?", id)))
                .rootCause().hasMessageContaining("permission denied");
        // the database rejects a self-decision even if the service were bypassed
        String requester = admin_.queryForObject("select requested_by from patient_access.merge_request where tenant_id='ten_d3' and id=?", String.class, id);
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("insert into patient_access.merge_request_decision (tenant_id, request_id, decision, decided_by, note) values ('ten_d3', ?, 'approved', ?, 'n')", id, requester)))
                .rootCause().hasMessageContaining("requester cannot decide");
        dup.decide(ctx("ten_d3", "adm-other", "admin", "*"), id, false, "not the same person");
        assertThat(dup.get(admin, id).status()).isEqualTo("rejected");
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("update patient_access.merge_request_decision set decision='approved' where tenant_id='ten_d3' and request_id=?", id)))
                .rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("delete from patient_access.merge_request_decision where tenant_id='ten_d3' and request_id=?", id)))
                .rootCause().hasMessageContaining("permission denied");
    }

    @Test
    void rlsBlocksCrossTenantReadAndWriteOfRequests() {
        var admin3 = ctx("ten_d3", "adm-rls", "admin", "*");
        String id = ensure(admin3, r3, r4);
        var t2 = ctx("ten_d2", "adm-rls2", "admin", "*");
        assertThat(tx.execute(t2, () -> app.queryForObject("select count(*) from patient_access.merge_request where id=?", Long.class, id))).isZero();   // read isolation (no tenant filter in the SQL)
        assertThatThrownBy(() -> tx.execute(t2, () -> app.update("insert into patient_access.merge_request (tenant_id, id, patient_a_id, patient_b_id, matched_fields, reason, requested_by) "
                + "values ('ten_d3', 'forged', ?, ?, array['phone'], 'x', 'evil')", r3.compareTo(r4) < 0 ? r3 : r4, r3.compareTo(r4) < 0 ? r4 : r3)))
                .rootCause().hasMessageContaining("row-level security");   // write isolation
    }
}
