package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.api.ArticleFeedbackProblemAdvice;
import com.opeshealth.platform.api.PlatformArticleFeedbackController;
import com.opeshealth.platform.api.ProblemAdvice;
import com.opeshealth.platform.api.PublicArticleFeedbackController;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.articlefeedback.ArticleFeedbackService;
import com.opeshealth.platform.application.articlefeedback.ArticleFeedbackService.Limits;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.articlefeedback.JdbcArticleFeedbackRepository;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Public article feedback (V60720) on real PostgreSQL as a NOBYPASSRLS login of opes_app: validation, honeypot, comments PENDING until an operator approves
 * them, rating dedupe/replace by the salted reader hash (no raw address stored), 429 rate limits, operator-only moderation with audit, the e-mail never
 * returned (and not even readable by the application role), and the RLS scopes themselves.
 */
class ArticleFeedbackTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static DataSourceTransactionManager tm;
    private static RlsTenantScopedTransactions tx;
    private static JdbcArticleFeedbackRepository repo;
    private static MockMvc pub, ops;
    private static final List<String> AUDIT = new CopyOnWriteArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ArticleFeedbackTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE af_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_af1','Synthetic Operator Tenant')");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("af_login", "postgres"), "af_login", "x");
        app = new JdbcTemplate(ds);
        tm = new DataSourceTransactionManager(ds);
        tx = new RlsTenantScopedTransactions(tm, app);
        repo = new JdbcArticleFeedbackRepository(app, tm);
        ArticleFeedbackService service = service(new Limits(100, 100, 1000, 100, 100, 1000, 1000));
        pub = publicMvc(service);
        ops = MockMvcBuilders.standaloneSetup(new PlatformArticleFeedbackController(service)).setControllerAdvice(new ArticleFeedbackProblemAdvice(), new ProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static ArticleFeedbackService service(Limits limits) {
        return new ArticleFeedbackService(repo, tx, (ctx, f, action, id, details) -> AUDIT.add(action + "|" + id + "|" + ctx.actorId() + "|" + details),
                Clock.systemUTC(), "synthetic-test-salt-0123456789", limits);
    }

    private static MockMvc publicMvc(ArticleFeedbackService service) {
        return MockMvcBuilders.standaloneSetup(new PublicArticleFeedbackController(service, 0)).setControllerAdvice(new ArticleFeedbackProblemAdvice(), new ProblemAdvice()).build();
    }

    private static TenantContext ctx(String actor, String... roles) { return new TenantContext("ten_af1", Set.of("*"), actor, Set.of(roles), false); }

    private static MockHttpServletRequestBuilder from(MockHttpServletRequestBuilder b, String address, String ua) {
        return b.with(r -> { r.setRemoteAddr(address); return r; }).header("User-Agent", ua);
    }

    private static MockHttpServletRequestBuilder comment(String slug, String json, String address) {
        return from(post("/api/v1/public/articles/" + slug + "/comments"), address, "Mozilla/5.0 (synthetic)").contentType(MediaType.APPLICATION_JSON).content(json);
    }

    private static MockHttpServletRequestBuilder rating(String slug, String json, String address, String ua) {
        return from(post("/api/v1/public/articles/" + slug + "/ratings"), address, ua).contentType(MediaType.APPLICATION_JSON).content(json);
    }

    private static JsonNode feedback(String slug) throws Exception {
        String body = pub.perform(get("/api/v1/public/articles/" + slug + "/feedback")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(body);
    }

    private static int rows(String table, String slug) { return owner.queryForObject("select count(*) from platform." + table + " where slug = ?", Integer.class, slug); }

    // ---- validation --------------------------------------------------------------------------------------------------------------------------------

    @Test
    void hostileOrMalformedInputIsRefusedWith400AndStoresNothing() throws Exception {
        String slug = "validation-article";
        String ok = "{\"name\":\"Ada\",\"body\":\"Useful article.\",\"website\":\"\"}";
        pub.perform(comment("Bad_Slug", ok, "10.0.0.1")).andExpect(status().isBadRequest());
        pub.perform(comment("ab", ok, "10.0.0.1")).andExpect(status().isBadRequest());
        pub.perform(comment("a".repeat(81), ok, "10.0.0.1")).andExpect(status().isBadRequest());
        pub.perform(get("/api/v1/public/articles/UPPER/feedback")).andExpect(status().isBadRequest());
        for (String bad : List.of("not json", "[]", "{\"body\":\"Useful article.\"}", "{\"name\":\"\",\"body\":\"Useful article.\"}", "{\"name\":\"" + "n".repeat(81) + "\",\"body\":\"ok ok\"}",
                "{\"name\":\"Ada\",\"body\":\"x\"}", "{\"name\":\"Ada\",\"body\":\"" + "b".repeat(2001) + "\"}", "{\"name\":\"Ada\",\"body\":\"  \"}",
                "{\"name\":\"Ada\",\"email\":\"not-an-email\",\"body\":\"Useful article.\"}", "{\"name\":\"Ada\",\"body\":42}", "{\"name\":[\"Ada\"],\"body\":\"Useful article.\"}",
                "{\"name\":\"Ada\",\"body\":\"see http://a.example and https://b.example and www.c.example\"}",
                "{\"name\":\"visit www.spam.example\",\"body\":\"Useful article.\"}", "{\"name\":\"Ada\\u0000\",\"body\":\"Useful article.\"}",
                "{\"name\":\"Ada\",\"body\":\"right-to-left \\u202e override\"}"))
            pub.perform(comment(slug, bad, "10.0.0.1")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.title").value("INVALID"));
        // exactly two links, 2000 characters and an optional valid e-mail are fine
        pub.perform(comment(slug, "{\"name\":\"Ada\",\"email\":\"ada@example.org\",\"body\":\"see http://a.example and https://b.example\"}", "10.0.0.1")).andExpect(status().isAccepted());
        pub.perform(comment(slug, "{\"name\":\"Ada\",\"body\":\"" + "b".repeat(2000) + "\"}", "10.0.0.1")).andExpect(status().isAccepted());
        assertThat(rows("article_comment", slug)).isEqualTo(2);
        for (String bad : List.of("{}", "{\"stars\":0}", "{\"stars\":6}", "{\"stars\":\"5\"}", "{\"stars\":4.5}", "{\"stars\":null}", "{\"stars\":99999999999}"))
            pub.perform(rating(slug, bad, "10.0.0.1", "ua")).andExpect(status().isBadRequest());
        assertThat(rows("article_rating", slug)).isZero();
        pub.perform(get("/api/v1/public/articles/" + slug + "/feedback").param("size", "51")).andExpect(status().isBadRequest());
        pub.perform(get("/api/v1/public/articles/" + slug + "/feedback").param("page", "-1")).andExpect(status().isBadRequest());
        pub.perform(get("/api/v1/public/articles/" + slug + "/feedback").param("page", "x")).andExpect(status().isBadRequest());
        pub.perform(comment(slug, "{\"name\":\"Ada\",\"body\":\"" + "b".repeat(17_000) + "\"}", "10.0.0.1")).andExpect(status().isBadRequest());
    }

    @Test
    void aFilledHoneypotIsAnsweredLikeASuccessAndStoresNothing() throws Exception {
        String slug = "honeypot-article";
        pub.perform(comment(slug, "{\"name\":\"Bot\",\"email\":\"bot@example.org\",\"body\":\"Buy now.\",\"website\":\"https://spam.example\"}", "10.0.0.2"))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("PENDING"));
        assertThat(rows("article_comment", slug)).isZero();
    }

    // ---- moderation --------------------------------------------------------------------------------------------------------------------------------

    @Test
    void commentsArePendingUntilApprovedAndTheEmailIsNeverReturned() throws Exception {
        String slug = "pending-article";
        pub.perform(comment(slug, "{\"name\":\"  Grace  \",\"email\":\"grace@example.org\",\"body\":\"<script>alert(1)</script> plain text stays as typed\",\"website\":\"\"}", "10.0.0.3"))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.message").value("Thank you. Your comment is awaiting moderation."));
        assertThat(feedback(slug).get("comments")).isEmpty();
        assertThat(owner.queryForObject("select email from platform.article_comment where slug = ?", String.class, slug)).isEqualTo("grace@example.org");

        TenantContextHolder.set(ctx("op-1", "platform_admin"));
        String list = ops.perform(get("/api/v1/platform/article-feedback/comments").param("status", "PENDING").param("slug", slug)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(list).doesNotContain("grace@example.org").doesNotContain("email").doesNotContain("readerHash");
        JsonNode item = JSON.readTree(list).get("items").get(0);
        String id = item.get("id").asString();
        assertThat(item.get("name").asString()).isEqualTo("Grace");
        assertThat(item.get("status").asString()).isEqualTo("PENDING");

        ops.perform(post("/api/v1/platform/article-feedback/comments/" + id + "/approve")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED")).andExpect(jsonPath("$.decidedBy").value("op-1")).andExpect(jsonPath("$.version").value(2));
        ops.perform(post("/api/v1/platform/article-feedback/comments/" + id + "/approve")).andExpect(status().isConflict());
        assertThat(AUDIT).anyMatch(a -> a.startsWith("APPROVE_ARTICLE_COMMENT|" + id + "|op-1|"));

        String page = pub.perform(get("/api/v1/public/articles/" + slug + "/feedback")).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsString();
        assertThat(page).doesNotContain("grace@example.org").doesNotContain("email").doesNotContain("readerHash").doesNotContain("10.0.0.3");
        JsonNode c = JSON.readTree(page).get("comments").get(0);
        assertThat(c.get("id").asString()).isEqualTo(id);
        assertThat(c.get("body").asString()).isEqualTo("<script>alert(1)</script> plain text stays as typed");   // stored and returned as text; the page escapes it
        assertThat(c.has("email")).isFalse();
        assertThat(c.get("createdAt").asString()).isNotBlank();

        // take it down again: reject also removes an approved comment
        TenantContextHolder.set(ctx("op-2", "saas_admin"));
        ops.perform(post("/api/v1/platform/article-feedback/comments/" + id + "/reject")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        assertThat(AUDIT).anyMatch(a -> a.startsWith("REJECT_ARTICLE_COMMENT|" + id + "|op-2|"));
        assertThat(feedback(slug).get("comments")).isEmpty();
        ops.perform(get("/api/v1/platform/article-feedback/comments").param("status", "REJECTED").param("slug", slug)).andExpect(jsonPath("$.items[0].id").value(id));
        ops.perform(post("/api/v1/platform/article-feedback/comments/00000000-0000-0000-0000-000000000000/approve")).andExpect(status().isNotFound());
        ops.perform(post("/api/v1/platform/article-feedback/comments/not-an-id/reject")).andExpect(status().isNotFound());
        ops.perform(get("/api/v1/platform/article-feedback/comments").param("status", "BOGUS")).andExpect(status().isBadRequest());
    }

    @Test
    void moderationIsForPlatformOperatorsOnly() throws Exception {
        String slug = "operators-only";
        pub.perform(comment(slug, "{\"name\":\"Lin\",\"body\":\"Good read.\"}", "10.0.0.4")).andExpect(status().isAccepted());
        String id = owner.queryForObject("select id from platform.article_comment where slug = ?", String.class, slug);
        for (String role : List.of("admin", "clinician", "triage_nurse", "patient", "research_officer", "accountant")) {
            TenantContextHolder.set(ctx("u-" + role, role));
            ops.perform(get("/api/v1/platform/article-feedback/comments")).andExpect(status().isForbidden());
            ops.perform(post("/api/v1/platform/article-feedback/comments/" + id + "/approve")).andExpect(status().isForbidden());
            ops.perform(post("/api/v1/platform/article-feedback/comments/" + id + "/reject")).andExpect(status().isForbidden());
        }
        assertThat(owner.queryForObject("select status from platform.article_comment where id = ?", String.class, id)).isEqualTo("PENDING");
        assertThat(AUDIT).noneMatch(a -> a.contains("|" + id + "|"));
        for (String role : List.of("saas_admin", "platform_admin")) {
            TenantContextHolder.set(ctx("u-" + role, role));
            ops.perform(get("/api/v1/platform/article-feedback/comments").param("slug", slug)).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(id));
        }
    }

    @Test
    void approvedCommentsArePagedNewestFirst() throws Exception {
        String slug = "paged-article";
        for (int i = 0; i < 3; i++) pub.perform(comment(slug, "{\"name\":\"R" + i + "\",\"body\":\"comment " + i + "\"}", "10.0.1." + i)).andExpect(status().isAccepted());
        TenantContextHolder.set(ctx("op-1", "platform_admin"));
        for (String id : owner.queryForList("select id from platform.article_comment where slug = ? order by created_at", String.class, slug))
            ops.perform(post("/api/v1/platform/article-feedback/comments/" + id + "/approve")).andExpect(status().isOk());
        pub.perform(get("/api/v1/public/articles/" + slug + "/feedback").param("size", "2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.comments.length()").value(2)).andExpect(jsonPath("$.comments[0].name").value("R2")).andExpect(jsonPath("$.hasMore").value(true));
        pub.perform(get("/api/v1/public/articles/" + slug + "/feedback").param("size", "2").param("page", "1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.comments.length()").value(1)).andExpect(jsonPath("$.comments[0].name").value("R0")).andExpect(jsonPath("$.hasMore").value(false));
        ops.perform(get("/api/v1/platform/article-feedback/comments").param("status", "APPROVED").param("slug", slug).param("limit", "2"))
                .andExpect(jsonPath("$.items.length()").value(2)).andExpect(jsonPath("$.nextCursor").value("2"));
    }

    // ---- ratings -----------------------------------------------------------------------------------------------------------------------------------

    @Test
    void oneRatingPerReaderPerArticleAndAReRatingReplacesIt() throws Exception {
        String slug = "rated-article";
        JsonNode empty = feedback(slug).get("rating");
        assertThat(empty.get("count").asLong()).isZero();
        assertThat(empty.get("distribution").get("5").asLong()).isZero();

        pub.perform(rating(slug, "{\"stars\":5}", "192.0.2.10", "Reader-A")).andExpect(status().isOk()).andExpect(jsonPath("$.stars").value(5)).andExpect(jsonPath("$.rating.count").value(1));
        pub.perform(rating(slug, "{\"stars\":3}", "192.0.2.10", "Reader-A")).andExpect(status().isOk()).andExpect(jsonPath("$.rating.count").value(1))
                .andExpect(jsonPath("$.rating.average").value(3.0)).andExpect(jsonPath("$.rating.distribution['3']").value(1)).andExpect(jsonPath("$.rating.distribution['5']").value(0));
        // another user agent behind the same address is another reader; the same reader on another article is a separate rating
        pub.perform(rating(slug, "{\"stars\":4}", "192.0.2.10", "Reader-B")).andExpect(status().isOk()).andExpect(jsonPath("$.rating.count").value(2)).andExpect(jsonPath("$.rating.average").value(3.5));
        pub.perform(rating("other-article", "{\"stars\":1}", "192.0.2.10", "Reader-A")).andExpect(status().isOk()).andExpect(jsonPath("$.rating.count").value(1));
        JsonNode r = feedback(slug).get("rating");
        assertThat(r.get("count").asLong()).isEqualTo(2);
        assertThat(r.get("average").asDouble()).isEqualTo(3.5);
        assertThat(r.get("distribution").properties().stream().map(java.util.Map.Entry::getKey).toList()).containsExactly("1", "2", "3", "4", "5");

        // only a salted hash is stored: never the address or the user agent
        List<String> hashes = owner.queryForList("select reader_hash from platform.article_rating where slug = ?", String.class, slug);
        assertThat(hashes).hasSize(2).allMatch(h -> h.matches("[0-9a-f]{64}"));
        String dump = owner.queryForObject("select string_agg(t::text, ' ') from platform.article_rating t", String.class);
        assertThat(dump).doesNotContain("192.0.2.10").doesNotContain("Reader-A");
        assertThat(owner.queryForList("select column_name from information_schema.columns where table_schema = 'platform' and table_name in ('article_rating', 'article_comment')", String.class))
                .noneMatch(c -> c.contains("ip") || c.contains("address") || c.contains("agent"));
    }

    // ---- rate limits -------------------------------------------------------------------------------------------------------------------------------

    @Test
    void perReaderPerAddressAndGlobalLimitsAnswer429WithRetryAfter() throws Exception {
        MockMvc tight = publicMvc(service(new Limits(2, 3, 2, 2, 100, 1000, 3)));
        String body = "{\"name\":\"Max\",\"body\":\"Another comment.\"}";
        tight.perform(comment("limit-one", body, "198.51.100.1")).andExpect(status().isAccepted());
        tight.perform(comment("limit-one", body, "198.51.100.1")).andExpect(status().isAccepted());
        tight.perform(comment("limit-one", body, "198.51.100.1")).andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));   // per reader (2/h)
        tight.perform(comment("limit-two", body, "198.51.100.1")).andExpect(status().isTooManyRequests());   // per address across articles (3/h)
        tight.perform(comment("limit-two", body, "198.51.100.2")).andExpect(status().isTooManyRequests());   // global (2/h)
        assertThat(rows("article_comment", "limit-one")).isEqualTo(2);
        assertThat(rows("article_comment", "limit-two")).isZero();

        tight.perform(rating("limit-rate", "{\"stars\":2}", "198.51.100.3", "ua")).andExpect(status().isOk());
        tight.perform(rating("limit-rate", "{\"stars\":3}", "198.51.100.3", "ua")).andExpect(status().isOk());
        tight.perform(rating("limit-rate", "{\"stars\":4}", "198.51.100.3", "ua")).andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
        assertThat(owner.queryForObject("select stars from platform.article_rating where slug = 'limit-rate'", Integer.class)).isEqualTo(3);

        for (int i = 0; i < 3; i++) tight.perform(from(get("/api/v1/public/articles/limit-rate/feedback"), "198.51.100.9", "ua")).andExpect(status().isOk());
        tight.perform(from(get("/api/v1/public/articles/limit-rate/feedback"), "198.51.100.9", "ua")).andExpect(status().isTooManyRequests());
    }

    // ---- database guarantees -----------------------------------------------------------------------------------------------------------------------

    @Test
    void theDatabaseScopesHoldWithoutTheService() {
        owner.update("insert into platform.article_comment (id, slug, author_name, email, body, status, reader_hash, created_at) values "
                + "('11111111-1111-1111-1111-111111111111', 'rls-article', 'P', 'p@example.org', 'pending one', 'PENDING', ?, now())", "a".repeat(64));
        // no scope bound: nothing visible, nothing writable
        assertThat(app.queryForObject("select count(*) from platform.article_comment", Integer.class)).isZero();
        assertThat(app.queryForObject("select count(*) from platform.article_rating", Integer.class)).isZero();
        assertThatThrownBy(() -> app.update("insert into platform.article_rating (slug, reader_hash, stars, created_at, updated_at) values ('rls-article', ?, 5, now(), now())", "b".repeat(64)))
                .rootCause().hasMessageContaining("row-level security");
        TransactionTemplate t = new TransactionTemplate(tm);
        // public scope: pending comments stay invisible, a submission cannot claim to be approved, the e-mail column is not readable at all
        t.executeWithoutResult(s -> {
            app.queryForObject("select set_config('app.article_feedback', 'public', true)", String.class);
            assertThat(app.queryForObject("select count(*) from platform.article_comment where slug = 'rls-article'", Integer.class)).isZero();
            assertThat(app.update("update platform.article_comment set status = 'APPROVED' where slug = 'rls-article'")).isZero();
        });
        assertThatThrownBy(() -> t.executeWithoutResult(s -> {
            app.queryForObject("select set_config('app.article_feedback', 'public', true)", String.class);
            app.update("insert into platform.article_comment (id, slug, author_name, body, status, reader_hash, created_at) values "
                    + "('22222222-2222-2222-2222-222222222222', 'rls-article', 'Q', 'self approved', 'APPROVED', ?, now())", "c".repeat(64));
        })).rootCause().hasMessageContaining("row-level security");
        assertThatThrownBy(() -> t.executeWithoutResult(s -> {
            app.queryForObject("select set_config('app.platform_actor', 'op-1', true)", String.class);
            app.queryForList("select email from platform.article_comment", String.class);
        })).rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> t.executeWithoutResult(s -> {
            app.queryForObject("select set_config('app.platform_actor', 'op-1', true)", String.class);
            app.update("delete from platform.article_comment where slug = 'rls-article'");
        })).rootCause().hasMessageContaining("permission denied");
        // the operator scope sees the queue
        assertThat(t.<Integer>execute(s -> {
            app.queryForObject("select set_config('app.platform_actor', 'op-1', true)", String.class);
            return app.queryForObject("select count(*) from platform.article_comment where slug = 'rls-article'", Integer.class);
        })).isEqualTo(1);
        assertThat(owner.queryForObject("select relforcerowsecurity from pg_class where oid = 'platform.article_comment'::regclass", Boolean.class)).isTrue();
        assertThat(owner.queryForObject("select relforcerowsecurity from pg_class where oid = 'platform.article_rating'::regclass", Boolean.class)).isTrue();
    }

    @Test
    void theSaltIsRequired() {
        assertThatThrownBy(() -> new ArticleFeedbackService(repo, tx, (c, f, a, i, d) -> { }, Clock.systemUTC(), "short", Limits.defaults()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
