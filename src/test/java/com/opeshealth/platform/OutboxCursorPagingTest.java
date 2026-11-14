package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.platform.application.OutboxReader;
import com.opeshealth.platform.application.WebhookPorts.Cursor;
import com.opeshealth.platform.application.WebhookPorts.EventEnvelope;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcOutboxReader;
import com.opeshealth.platform.infrastructure.persistence.JdbcWebhookRepository;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.File;
import java.sql.Connection;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * D392 regression: the outbox cursors (JdbcOutboxReader.after, used by the dispense feed, and JdbcWebhookRepository.eventsAfter, the webhook fan-out)
 * compare {@code (occurred_at, event_id::text) > (?, ?)} but order by the uuid {@code event_id}. This is consistent because PostgreSQL's canonical uuid text
 * (lowercase hex, hyphens at fixed positions) sorts exactly like the uuid bytes. Many events share one occurred_at here, with ids chosen so that any
 * digit/letter or position mix-up would show; paging with a small limit must return every event exactly once, in order.
 */
class OutboxCursorPagingTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate owner;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static final String TENANT = "ten_oc";
    private static final String TYPE = "stock.dispensed";
    private static final Instant T0 = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);
    private static final List<String> EXPECTED = new ArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        File root = new File(OutboxCursorPagingTest.class.getResource("/db/migration").toURI());
        for (File d : Objects.requireNonNull(root.listFiles(File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE oc_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('" + TENANT + "', 'Synthetic'), ('ten_other', 'Other')");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("oc_login", "postgres"), "oc_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);

        // ids that differ only where a text/uuid or digit/letter mismatch would reorder them, plus random ones; three timestamps, 15+ events each
        List<String> crafted = List.of("00000000-0000-0000-0000-000000000009", "00000000-0000-0000-0000-00000000000a", "00000000-0000-0000-0000-0000000000a0",
                "00000000-0000-0000-0000-000000000090", "0000000a-0000-0000-0000-000000000000", "00000009-ffff-ffff-ffff-ffffffffffff", "90000000-0000-0000-0000-000000000000",
                "a0000000-0000-0000-0000-000000000000", "9fffffff-ffff-ffff-ffff-ffffffffffff", "00000000-000a-0000-0000-000000000000", "00000000-0009-ffff-ffff-ffffffffffff",
                "ffffffff-ffff-ffff-ffff-fffffffffff0", "ffffffff-ffff-ffff-ffff-ffffffffffff");
        List<Object[]> rows = new ArrayList<>();
        for (int slot = 0; slot < 3; slot++) {
            Instant at = T0.plusSeconds(slot);
            for (String id : crafted) rows.add(new Object[] {id(slot, id), at});
            for (int i = 0; i < 10; i++) rows.add(new Object[] {UUID.randomUUID().toString(), at});
        }
        for (Object[] r : rows) {
            owner.update("insert into platform.outbox_events (event_id, tenant_id, aggregate_type, aggregate_id, event_type, payload, occurred_at) values (?::uuid, ?, 'stock', 'agg', ?, '{}'::jsonb, ?)",
                    r[0], TENANT, TYPE, Timestamp.from((Instant) r[1]));
            owner.update("insert into platform.outbox_events (event_id, tenant_id, aggregate_type, aggregate_id, event_type, payload, occurred_at) values (gen_random_uuid(), 'ten_other', 'stock', 'agg', ?, '{}'::jsonb, ?)",
                    TYPE, Timestamp.from((Instant) r[1]));
        }
        EXPECTED.addAll(owner.queryForList("select event_id::text from platform.outbox_events where tenant_id = ? order by occurred_at, event_id", String.class, TENANT));
        assertThat(EXPECTED).hasSize(rows.size());
    }

    /** The crafted ids get the slot number in a position that keeps their relative shape (they must stay unique across slots). */
    private static String id(int slot, String base) { return base.substring(0, 19) + Integer.toHexString(slot) + base.substring(20); }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    private static TenantContext ctx() { return new TenantContext(TENANT, Set.of("*"), "system:test", Set.of("admin"), false); }

    @Test
    void outboxReaderPagesThroughTiedTimestampsWithoutSkipOrDuplicate() {
        OutboxReader reader = new JdbcOutboxReader(tx, app);
        for (int limit : new int[] {1, 2, 3, 7}) {
            List<String> seen = new ArrayList<>();
            Instant at = null;
            String id = null;
            while (true) {
                List<OutboxReader.Event> page = reader.after(ctx(), TYPE, at, id, limit);
                if (page.isEmpty()) break;
                for (OutboxReader.Event e : page) seen.add(e.eventId());
                OutboxReader.Event last = page.get(page.size() - 1);
                at = last.occurredAt();
                id = last.eventId();   // the opaque position handed to a consumer: (occurred_at, event_id text), unchanged
            }
            assertThat(seen).as("limit " + limit).containsExactlyElementsOf(EXPECTED);
            assertThat(new HashSet<>(seen)).hasSize(seen.size());
        }
    }

    @Test
    void webhookFanOutPagesThroughTiedTimestampsWithoutSkipOrDuplicate() {
        JdbcWebhookRepository repo = new JdbcWebhookRepository(app);
        for (int limit : new int[] {1, 4, 5}) {
            List<String> seen = new ArrayList<>();
            // the initial cursor written by the repository is (start, '') - a non-uuid string, which is why the comparison must stay textual
            Cursor cur = new Cursor(T0.minusSeconds(1), "");
            while (true) {
                Cursor c = cur;
                List<EventEnvelope> page = tx.execute(ctx(), () -> repo.eventsAfter(TENANT, c, Instant.now(), limit));
                if (page.isEmpty()) break;
                for (EventEnvelope e : page) seen.add(e.eventId());
                EventEnvelope last = page.get(page.size() - 1);
                cur = new Cursor(last.occurredAt(), last.eventId());
            }
            assertThat(seen).as("limit " + limit).containsExactlyElementsOf(EXPECTED);
        }
    }

    @Test
    void uuidOrderEqualsCanonicalTextOrderInEveryCollation() {
        // property over 5,000 random ids plus the crafted ones: ordering by the uuid and by its text (database default collation, "C", "POSIX") is identical
        owner.execute("create table public.uuid_order_probe as select gen_random_uuid() as u from generate_series(1, 5000) union all select event_id from platform.outbox_events");
        for (String collate : new String[] {"", " collate \"C\"", " collate \"POSIX\"", " collate \"default\""}) {
            Integer mismatches = owner.queryForObject("select count(*) from (select row_number() over (order by u) a, row_number() over (order by u::text" + collate + ") b from public.uuid_order_probe) x where a <> b", Integer.class);
            assertThat(mismatches).as("collation" + collate).isZero();
        }
    }
}
