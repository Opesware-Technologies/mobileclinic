package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.governance.api.AccessReviewController;
import com.opeshealth.governance.api.ESignaturesController;
import com.opeshealth.governance.api.GovernanceProblemAdvice;
import com.opeshealth.governance.application.AccessReviewService;
import com.opeshealth.governance.application.ESignatureService;
import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.infrastructure.JdbcSignatureRepository;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Module 4 (electronic signature) and module 87 (access review) on real PostgreSQL as the NOBYPASSRLS app role. Synthetic data only. */
class TypedPackSignatureAccessReviewTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static RlsTenantScopedTransactions tx;
    private static ESignatureService sig;
    private static AccessReviewService review;
    private static MockMvc mvc;
    private static final List<String> AUDITED = new ArrayList<>();
    private static final String H = "a".repeat(64);

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(TypedPackSignatureAccessReviewTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE tp_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_t' || g, 'T' || g FROM generate_series(1, 4) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_t1','api.e_signature',true), ('ten_t1','api.access_review',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("tp_login", "postgres"), "tp_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        var idem = new JdbcIdempotencyKeys(app);
        var repo = new JdbcSignatureRepository(app);
        AuditRecorder rec = (ctx, fac, action, entity, details) -> AUDITED.add(action + "|" + entity);
        sig = new ESignatureService(tx, repo, idem, Clock.systemUTC()).withAudit(rec);
        review = new AccessReviewService(tx, repo, idem, Clock.systemUTC()).withAudit(rec);
        mvc = MockMvcBuilders.standaloneSetup(new ESignaturesController(sig, flags), new AccessReviewController(review, flags)).setControllerAdvice(new GovernanceProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, boolean mfa) { return new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), mfa); }

    private static GovernanceException fail(Runnable r) {
        try { r.run(); } catch (GovernanceException e) { return e; }
        throw new AssertionError("expected GovernanceException");
    }

    @Test
    void signatureCapturesIntentSignerHashAndChainsAndVerifies() {
        var c = ctx("ten_t2", "clinician", false);
        var a = sig.sign(c, "discharge_summary", "doc-1", H, "I approve this discharge summary", true, "k1");
        assertThat(a.signerId()).isEqualTo("u-clinician");
        assertThat(a.signatureLevel()).isEqualTo("simple");
        assertThat(a.prevHash()).isEqualTo("0".repeat(64));
        assertThat(sig.sign(c, "discharge_summary", "doc-1", H, "I approve this discharge summary", true, "k1").id()).isEqualTo(a.id());   // replay
        var b = sig.sign(ctx("ten_t2", "admin", true), "consent", "doc-2", "b".repeat(64), "I consent to the stated plan", true, "k2");
        assertThat(b.prevHash()).isEqualTo(a.recordHash());
        assertThat(b.signatureLevel()).isEqualTo("advanced");
        assertThat(sig.verify(c, a.id(), H).valid()).isTrue();
        assertThat(sig.verify(c, a.id(), "c".repeat(64)).documentMatches()).isFalse();
        assertThat(sig.verifyChain(c).intact()).isTrue();
        assertThat(sig.verifyChain(c).checked()).isEqualTo(2);
        assertThat(AUDITED).contains("GENERATE_DOCUMENT|" + a.id());
        assertThat(fail(() -> sig.sign(c, "x", "y", H, "I approve this document", true, "k1")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
    }

    @Test
    void signatureValidationRolesAndTenantIsolation() {
        assertThat(fail(() -> sig.sign(ctx("ten_t3", "patient", false), null, null, null, null, false, "x")).kind()).isEqualTo(Kind.FORBIDDEN);   // role before body
        var c = ctx("ten_t3", "clinician", false);
        assertThat(fail(() -> sig.sign(c, "t", "r", "nothex", "I approve this document", true, "x")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> sig.sign(c, "t", "r", H, "short", true, "x")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> sig.sign(c, "t", "r", H, "I approve this document", false, "x")).kind()).isEqualTo(Kind.INVALID);
        var s = sig.sign(c, "t", "r", H, "I approve this document", true, "x");
        assertThat(fail(() -> sig.get(ctx("ten_t4", "admin", false), s.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(sig.verifyChain(ctx("ten_t4", "admin", false)).checked()).isZero();
    }

    @Test
    void recordsAreAppendOnlyAndTamperingIsDetected() {
        var c = ctx("ten_t2", "clinician", false);
        var s = sig.sign(c, "t", "tamper", H, "I approve this document", true, "kt");
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("update governance.e_signature set intent_text = 'I did not sign this' where id = ?", s.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(c, () -> app.update("delete from governance.e_signature"))).isInstanceOf(Exception.class);
        // the table owner bypasses grants; disable the trigger to simulate a privileged tamper, then the hash chain must flag it
        owner.execute("alter table governance.e_signature disable trigger e_signature_immutable");
        owner.update("update governance.e_signature set document_hash = ? where id = ?", "d".repeat(64), s.id());
        owner.execute("alter table governance.e_signature enable trigger e_signature_immutable");
        assertThat(sig.verify(c, s.id(), null).valid()).isFalse();
        var chain = sig.verifyChain(c);
        assertThat(chain.intact()).isFalse();
        assertThat(chain.firstBrokenId()).isEqualTo(s.id());
    }

    @Test
    void accessReviewReportCsvAndAttestation() {
        owner.update("insert into platform.roles (tenant_id, role_key, name, badge, description, sort_order, created_at) values ('ten_t2','nurse_syn','Nurse','n','d',1,now()) on conflict do nothing");
        owner.update("insert into platform.role_assignment_events (event_id, tenant_id, subject_id, role_key, action, actor_id, occurred_at) values (gen_random_uuid(),'ten_t2','=cmd|synthetic','nurse_syn','grant','u-admin',now())");
        owner.update("insert into platform.role_assignment_events (event_id, tenant_id, subject_id, role_key, action, actor_id, occurred_at) values (gen_random_uuid(),'ten_t2','user-b','nurse_syn','grant','u-admin',now())");
        owner.update("insert into platform.role_assignment_events (event_id, tenant_id, subject_id, role_key, action, actor_id, occurred_at) values (gen_random_uuid(),'ten_t2','user-b','nurse_syn','revoke','u-admin',now())");
        var admin = ctx("ten_t2", "admin", true);
        var r = review.report(admin);
        assertThat(r.rows()).extracting(x -> x.subjectId()).containsExactly("=cmd|synthetic");   // revoked assignment is gone
        assertThat(review.csv(admin)).contains("\"'=cmd|synthetic\"").doesNotContain("user-b");
        var a = review.attest(admin, "approved", null, r.reportHash(), "ak1");
        assertThat(a.reviewerId()).isEqualTo("u-admin");
        assertThat(review.attest(admin, "approved", null, r.reportHash(), "ak1").id()).isEqualTo(a.id());
        assertThat(fail(() -> review.attest(admin, "changes_required", null, r.reportHash(), "ak2")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> review.attest(admin, "approved", null, "e".repeat(64), "ak3")).kind()).isEqualTo(Kind.VERSION_CONFLICT);   // stale report
        assertThat(review.attestations(admin, null, 10)).hasSize(1);
        assertThat(fail(() -> review.report(ctx("ten_t2", "clinician", false))).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(review.report(ctx("ten_t4", "admin", false)).rows()).isEmpty();   // tenant isolation
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("delete from governance.access_review_attestation"))).isInstanceOf(Exception.class);
    }

    @Test
    void httpLayerIsFlagGatedKeyedAndRoleChecked() throws Exception {
        TenantContextHolder.set(ctx("ten_t2", "admin", false));
        mvc.perform(get("/api/v1/governance/e-signatures")).andExpect(status().isNotFound());           // flag OFF
        mvc.perform(get("/api/v1/governance/access-reviews/report")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_t1", "clinician", false));
        String body = "{\"documentType\":\"consent\",\"documentRef\":\"d9\",\"documentHash\":\"" + H + "\",\"intentText\":\"I approve this document\",\"consentElectronic\":true}";
        mvc.perform(post("/api/v1/governance/e-signatures").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/governance/e-signatures").header("Idempotency-Key", "h1").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
        mvc.perform(get("/api/v1/governance/e-signatures/chain-verification")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/governance/access-reviews/report")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_t1", "admin", false));
        mvc.perform(get("/api/v1/governance/access-reviews/report?format=csv")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/governance/access-reviews/report?format=xml")).andExpect(status().isBadRequest());
    }
}
