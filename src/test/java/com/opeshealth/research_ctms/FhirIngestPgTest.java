package com.opeshealth.research_ctms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.governance.domain.AuditEntries;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.research_ctms.application.FhirIngestService;
import com.opeshealth.research_ctms.application.ResearchException;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.infrastructure.JdbcFhirIngestRepository;
import com.opeshealth.research_ctms.infrastructure.OutboxResearchEvents;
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
import tools.jackson.databind.json.JsonMapper;

/**
 * Module 86 FHIR ingest on real PostgreSQL as the NOBYPASSRLS app role: a valid bundle is stored and announced on the outbox, a retry returns the original outcome, a rejected bundle is dead-lettered and can be
 * replayed or dismissed, and every audit entry uses an action the tenant audit chain accepts. Synthetic bundles only.
 */
class FhirIngestPgTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static FhirIngestService svc;
    private static final List<String> auditActions = new ArrayList<>();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(FhirIngestPgTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE fi_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_f' || g, 'F' || g FROM generate_series(1, 4) g");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("fi_login", "postgres"), "fi_login", "x");
        app = new JdbcTemplate(ds);
        var tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        // the governance recorder refuses an action that is not on the tenant chain: the same rule here
        AuditRecorder audit = (ctx, facilityId, action, entityId, details) -> {
            if (!AuditEntries.TENANT_ACTIONS.contains(action)) throw new IllegalStateException("unknown audit action " + action);
            auditActions.add(action);
        };
        svc = new FhirIngestService(tx, new JdbcFhirIngestRepository(app), new OutboxResearchEvents(app), new JdbcIdempotencyKeys(app), audit, Clock.systemUTC());
    }

    @AfterAll
    static void stop() throws Exception { if (pg != null) pg.close(); }

    private static TenantContext ctx(String tenant, Set<String> facilities) { return new TenantContext(tenant, facilities, "actor-1", Set.of("admin"), true); }

    private static Object bundle(String... dispenseIds) {
        StringBuilder e = new StringBuilder("{\"resource\":{\"resourceType\":\"Patient\",\"id\":\"pt-synth-1\",\"gender\":\"female\"}}");
        for (String id : dispenseIds)
            e.append(",{\"resource\":{\"resourceType\":\"MedicationDispense\",\"id\":\"").append(id).append("\",\"subject\":{\"reference\":\"Patient/pt-synth-1\"},\"medicationCodeableConcept\":{\"text\":\"Synthetic Drug\",\"coding\":[{\"code\":\"P01BF01\",\"display\":\"synthetic\"}]},\"quantity\":{\"value\":12,\"unit\":\"tablets\"},\"daysSupply\":{\"value\":3}}}");
        return JSON.readValue("{\"resourceType\":\"Bundle\",\"entry\":[" + e + "]}", Object.class);
    }

    private static int rows(String tenant) { return owner.queryForObject("select count(*) from research_ctms.fhir_dispensation where tenant_id = ?", Integer.class, tenant); }

    private static int events(String tenant, String type) { return owner.queryForObject("select count(*) from platform.outbox_events where tenant_id = ? and event_type = ?", Integer.class, tenant, type); }

    @Test
    void aValidBundleIsStoredAnnouncedAuditedAndRetriedIdempotently() {
        var c = ctx("ten_f1", Set.of("*"));
        auditActions.clear();
        var out = svc.ingest(c, "fac-a", "Centre", bundle("d1", "d2", "d1"), "k-1");
        assertThat(out.rejected()).isFalse();
        assertThat(out.ingestedCount()).isEqualTo(2);
        assertThat(out.skippedDuplicatesCount()).isEqualTo(1);
        var row = owner.queryForMap("select * from research_ctms.fhir_dispensation where tenant_id = 'ten_f1' and external_key = 'fac-a::d1'");
        assertThat(row.get("patient_ref")).isEqualTo("pt-synth-1");
        assertThat(row.get("atc_code")).isEqualTo("P01BF01");
        assertThat(row.get("region")).isEqualTo("Centre");
        assertThat(row.get("days_supply")).isEqualTo(3);
        assertThat(row.get("date_of_birth")).isNull();
        assertThat(events("ten_f1", "research_ctms.fhir_ingest.completed")).isEqualTo(1);
        assertThat(auditActions).containsExactly("IMPORT_DATA");
        // the same key and request: the original outcome, nothing written twice
        assertThat(svc.ingest(c, "fac-a", "Centre", bundle("d1", "d2", "d1"), "k-1")).isEqualTo(out);
        assertThat(rows("ten_f1")).isEqualTo(2);
        assertThat(events("ten_f1", "research_ctms.fhir_ingest.completed")).isEqualTo(1);
        assertThatThrownBy(() -> svc.ingest(c, "fac-a", "Centre", bundle("d9"), "k-1")).isInstanceOfSatisfying(ResearchException.class, e -> assertThat(e.kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT));
        // a new request carrying a stored key is a duplicate
        assertThat(svc.ingest(c, "fac-a", "Centre", bundle("d1"), "k-2").skippedDuplicatesCount()).isEqualTo(1);
        assertThat(rows("ten_f1")).isEqualTo(2);
        // facility scope
        assertThatThrownBy(() -> svc.ingest(ctx("ten_f1", Set.of("fac-b")), "fac-a", null, bundle("d5"), "k-3")).isInstanceOfSatisfying(ResearchException.class, e -> assertThat(e.kind()).isEqualTo(Kind.FACILITY_FORBIDDEN));
        assertThatThrownBy(() -> app.update("delete from research_ctms.fhir_dispensation")).hasRootCauseMessage("ERROR: permission denied for table fhir_dispensation");
    }

    @Test
    void aRejectedBundleIsDeadLetteredThenReplayedWithACorrectedBundle() {
        var c = ctx("ten_f2", Set.of("*"));
        auditActions.clear();
        Object bad = JSON.readValue("{\"resourceType\":\"Bundle\",\"entry\":[{\"resource\":{\"resourceType\":\"MedicationDispense\",\"quantity\":{\"value\":\"NaN\"}}}]}", Object.class);
        var out = svc.ingest(c, "fac-a", null, bad, "k-bad");
        assertThat(out.rejected()).isTrue();
        assertThat(out.deadLetterId()).isNotNull();
        assertThat(out.errors()).hasSize(4);
        assertThat(svc.ingest(c, "fac-a", null, bad, "k-bad")).isEqualTo(out);
        assertThat(rows("ten_f2")).isZero();
        assertThat(svc.list(c, "pending_replay", null, 50)).extracting(d -> d.id()).containsExactly(out.deadLetterId());
        assertThat(svc.list(ctx("ten_f3", Set.of("*")), null, null, 50)).isEmpty();
        // replaying the stored payload still fails and leaves the entry pending
        var still = svc.replay(c, out.deadLetterId(), null, "k-replay-1");
        assertThat(still.errors()).hasSize(4);
        assertThat(svc.get(c, out.deadLetterId()).status()).isEqualTo("pending_replay");
        // a corrected bundle is ingested and the payload is cleared
        var fixed = svc.replay(c, out.deadLetterId(), bundle("r1"), "k-replay-2");
        assertThat(fixed.ingestedCount()).isEqualTo(1);
        assertThat(svc.get(c, out.deadLetterId()).status()).isEqualTo("replayed");
        assertThat(owner.queryForObject("select raw_payload is null from research_ctms.fhir_dead_letter where tenant_id = 'ten_f2' and id = ?", Boolean.class, out.deadLetterId())).isTrue();
        assertThat(rows("ten_f2")).isEqualTo(1);
        assertThat(auditActions).containsExactly("IMPORT_DATA");
        assertThatThrownBy(() -> svc.replay(c, out.deadLetterId(), bundle("r2"), "k-replay-3")).isInstanceOfSatisfying(ResearchException.class, e -> assertThat(e.kind()).isEqualTo(Kind.VERSION_CONFLICT));
        // dismissal of another pending entry
        var second = svc.ingest(c, "fac-a", null, JSON.readValue("{\"resourceType\":\"Patient\"}", Object.class), "k-bad-2");
        assertThat(svc.dismiss(c, second.deadLetterId()).status()).isEqualTo("dismissed");
    }

    /** D1658: over-limit or mistyped input is a validation refusal (dead-lettered with the reason), never a database error. */
    @Test
    void overLimitInputIsRefusedNotA500() {
        var c = ctx("ten_f4", Set.of("*"));
        assertThatThrownBy(() -> svc.ingest(c, "f".repeat(65), null, bundle("b1"), "k-b0")).isInstanceOfSatisfying(ResearchException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        assertThatThrownBy(() -> svc.ingest(c, "fac-a", "r".repeat(81), bundle("b1"), "k-b00")).isInstanceOfSatisfying(ResearchException.class, e -> assertThat(e.kind()).isEqualTo(Kind.INVALID));
        String head = "{\"resourceType\":\"Bundle\",\"entry\":[{\"resource\":{\"resourceType\":\"Patient\",\"id\":\"PID\"}},{\"resource\":{\"resourceType\":\"MedicationDispense\",\"id\":\"b2\",\"subject\":{\"reference\":\"Patient/PID\"},";
        String med = "\"medicationCodeableConcept\":{\"text\":\"X\",\"coding\":[{\"code\":\"P01BF01\"}]}";
        String[] bad = {
                head.replace("PID", "p".repeat(65)) + med + ",\"quantity\":{\"value\":1}}}]}",
                head.replace("PID", "p1") + "\"medicationCodeableConcept\":{\"text\":\"" + "x".repeat(301) + "\",\"coding\":[{\"code\":\"" + "A".repeat(21) + "\"}]},\"quantity\":{\"value\":1}}}]}",
                head.replace("PID", "p1") + med + ",\"quantity\":{\"value\":1000000000}}}]}",
                head.replace("PID", "p1") + med + ",\"quantity\":{\"value\":0.0001}}}]}",
                head.replace("PID", "p1") + med + ",\"quantity\":{\"value\":1},\"daysSupply\":{\"value\":99999999999}}}]}",
                head.replace("PID", "p1") + med + ",\"quantity\":{\"value\":1,\"unit\":\"" + "u".repeat(41) + "\"}}}]}",
                "[" + head.replace("PID", "p1") + med + ",\"quantity\":{\"value\":1}}}]}]"};
        int n = 0;
        for (String b : bad) {
            var out = svc.ingest(c, "fac-a", null, JSON.readValue(b, Object.class), "k-b" + (++n));
            assertThat(out.rejected()).as(b).isTrue();
            assertThat(out.deadLetterId()).as(b).isNotNull();
            assertThat(out.errors()).as(b).isNotEmpty();
        }
        assertThat(rows("ten_f4")).isZero();
        assertThat(svc.list(c, "pending_replay", null, 50)).hasSize(bad.length);
        // the largest and smallest values the column holds are stored exactly
        var ok = svc.ingest(c, "fac-a", null, JSON.readValue(head.replace("PID", "p1") + med + ",\"quantity\":{\"value\":999999999.999},\"daysSupply\":{\"value\":36500}}}]}", Object.class), "k-b-ok");
        assertThat(ok.ingestedCount()).isEqualTo(1);
        assertThat(owner.queryForObject("select quantity from research_ctms.fhir_dispensation where tenant_id = 'ten_f4'", java.math.BigDecimal.class)).isEqualByComparingTo("999999999.999");
        // D1659: no gender in the bundle is stored as FHIR 'unknown' (V60071 widened the check)
        assertThat(owner.queryForObject("select gender from research_ctms.fhir_dispensation where tenant_id = 'ten_f4'", String.class)).isEqualTo("unknown");
    }
}
