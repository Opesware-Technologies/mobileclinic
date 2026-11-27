package com.opeshealth.mobile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.outpatient_clinical.api.draft.ClinicalDraftController;
import com.opeshealth.outpatient_clinical.application.draft.ClinicalDraftService;
import com.opeshealth.outpatient_clinical.application.handover.MobileNotesService;
import com.opeshealth.outpatient_clinical.application.handover.MobileNotesService.NoteInput;
import com.opeshealth.outpatient_clinical.infrastructure.OutboxOutpatientEvents;
import com.opeshealth.outpatient_clinical.infrastructure.PatientAccessPatientDirectory;
import com.opeshealth.outpatient_clinical.infrastructure.draft.JdbcClinicalDraftRepository;
import com.opeshealth.outpatient_clinical.infrastructure.draft.JdbcHandoffResources;
import com.opeshealth.outpatient_clinical.infrastructure.handover.JdbcMobileNotesRepository;
import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.api.FormRegisterProblemAdvice;
import com.opeshealth.platform.api.HandoffController;
import com.opeshealth.platform.api.ProblemAdvice;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.handoff.HandoffRepository.Link;
import com.opeshealth.platform.application.handoff.HandoffService;
import com.opeshealth.platform.application.handoff.HandoffService.TransferInput;
import com.opeshealth.platform.application.handoff.UserAgents;
import com.opeshealth.platform.application.ratelimit.RateLimitedException;
import com.opeshealth.platform.application.ratelimit.RateLimiter;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.handoff.HandoffConfig;
import com.opeshealth.platform.infrastructure.handoff.JdbcHandoffRepository;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * "Continue on another device" on real PostgreSQL as the NOBYPASSRLS app role: pairing (code expiry, single use, burn rules, other user, number matching),
 * device links and revocation, transfers (facility re-check on acceptance, expiry, idempotency), server drafts (If-Match / 412) and the editing lease, rate
 * limits, audit, RLS / grants, and the HTTP layer (flag, role before body, ETag, no-store). Synthetic data only.
 */
class HandoffTest {
    /** A clock the tests move forward. */
    static final class TestClock extends Clock {
        volatile Instant now = Instant.parse("2026-11-20T10:00:00Z");
        void advance(Duration d) { now = now.plus(d); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static RlsTenantScopedTransactions tx;
    private static PatientService patients;
    private static MobileNotesService notes;
    private static HandoffService svc, limited;
    private static ClinicalDraftService drafts;
    private static MockMvc mvc;
    private static final List<String> AUDIT = new CopyOnWriteArrayList<>();
    private static final TestClock CLOCK = new TestClock();
    private static final String CHROME = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36";

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(HandoffTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE ho_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('ten_ho1','H1'),('ten_ho2','H2'),('ten_ho3','H3')");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_ho1','api.mobile_practitioner',true),('ten_ho2','api.mobile_practitioner',true)");
        }
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("ho_login", "postgres"), "ho_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(CLOCK), CLOCK);
        AuditRecorder audit = (ctx, f, action, id, details) -> AUDIT.add(action + "|" + id + "|" + ctx.actorId() + "|" + details);
        var idem = new JdbcIdempotencyKeys(app);
        svc = new HandoffService(tx, new JdbcHandoffRepository(app), new JdbcHandoffResources(app), HandoffConfig.outbox(app), idem, audit, CLOCK, HandoffService.Settings.defaults(),
                new RateLimiter("p", RateLimiter.Config.of(10_000, 600), CLOCK), new RateLimiter("c", RateLimiter.Config.of(10_000, 60), CLOCK));
        limited = new HandoffService(tx, new JdbcHandoffRepository(app), new JdbcHandoffResources(app), HandoffConfig.outbox(app), idem, audit, CLOCK, HandoffService.Settings.defaults(),
                new RateLimiter("p", RateLimiter.Config.of(5, 600), CLOCK), new RateLimiter("c", RateLimiter.Config.of(10, 60), CLOCK));
        notes = new MobileNotesService(tx, new JdbcMobileNotesRepository(app), new PatientAccessPatientDirectory(patients), new OutboxOutpatientEvents(app), idem, audit, CLOCK);
        drafts = new ClinicalDraftService(tx, new JdbcClinicalDraftRepository(app), notes, new PatientAccessPatientDirectory(patients), svc, new OutboxOutpatientEvents(app), audit, CLOCK,
                Duration.ofSeconds(60));
        mvc = MockMvcBuilders.standaloneSetup(new HandoffController(svc, flags, 0), new ClinicalDraftController(drafts, flags))
                .setControllerAdvice(new FormRegisterProblemAdvice(), new ProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String actor, String... fac) { return new TenantContext(tenant, Set.of(fac), actor, Set.of(role), false); }

    private static Patient patient(String tenant, String fac) {
        return patients.register(new TenantContext(tenant, Set.of(fac), "u-admin", Set.of("admin"), false), fac, new Patient(null, null, null, null, "Synthetic Handoff Patient", 44,
                Patient.Gender.FEMALE, "+237600000097", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    private static Kind fail(Runnable r) {
        try { r.run(); } catch (Failure f) { return f.kind(); }
        throw new AssertionError("expected a failure");
    }

    private static HandoffService.PcInfo pc(String sid) { return new HandoffService.PcInfo(CHROME, "198.51.100.7", sid); }

    /** Pairs the actor's PC and phone and returns the link. */
    private static Link link(TenantContext c) {
        var p = svc.createPairing(c, pc(null));
        svc.claim(c, p.code(), "Synthetic phone", "203.0.113.1");
        return svc.approve(c, p.pairing().id(), p.matchNumber());
    }

    private static int wrong(int right) { return right == 99 ? 98 : right + 1; }

    @Test
    void pairingHappyPathStoresOnlyHashesAndIsAudited() {
        var c = ctx("ten_ho1", "clinician", "u-pair", "f1");
        AUDIT.clear();
        var created = svc.createPairing(c, pc("sid-1"));
        assertThat(created.code()).matches("^[0-9A-HJKMNP-TV-Z]{8}$");
        assertThat(created.matchNumber()).isBetween(10, 99);
        assertThat(created.qrPayload()).isEqualTo("medicabria://pair?p=" + created.pairing().id() + "&c=" + created.code());
        assertThat(created.pairing().expiresAt()).isEqualTo(CLOCK.instant().plusSeconds(120));
        assertThat(created.pairing().pcBrowser()).isEqualTo("Chrome");
        assertThat(created.pairing().pcOs()).isEqualTo("Windows");
        assertThat(created.pairing().pcSessionId()).isEqualTo("sid-1");
        // only hashes: neither the code nor the number appears anywhere in the row
        String row = owner.queryForObject("select row_to_json(p)::text from platform.handoff_pairing p where id = ?::uuid", String.class, created.pairing().id());
        assertThat(row).doesNotContain(created.code()).doesNotContain("\"" + created.matchNumber() + "\"");

        // the phone types it in lower case with a hyphen; Crockford O/I/L tolerated
        String typed = created.code().toLowerCase().substring(0, 4) + "-" + created.code().toLowerCase().substring(4);
        var claimed = svc.claim(c, typed, "Synthetic Android phone", "203.0.113.2");
        assertThat(claimed.choices()).hasSize(3).doesNotHaveDuplicates().contains(created.matchNumber());
        assertThat(svc.statusAt(svc.pairing(c, created.pairing().id(), "sid-1"))).isEqualTo("claimed");
        assertThat(fail(() -> svc.pairing(c, created.pairing().id(), "another-browser-session"))).isEqualTo(Kind.NOT_FOUND);

        Link l = svc.approve(c, created.pairing().id(), created.matchNumber());
        assertThat(l.expiresAt()).isEqualTo(CLOCK.instant().plus(Duration.ofHours(12)));
        assertThat(l.phoneLabel()).isEqualTo("Synthetic Android phone");
        var polled = svc.pairing(c, created.pairing().id(), "sid-1");
        assertThat(svc.statusAt(polled)).isEqualTo("approved");
        assertThat(polled.linkId()).isEqualTo(l.id());
        assertThat(svc.links(c)).extracting(Link::id).contains(l.id());
        assertThat(svc.activeLink(c, l.id())).get().extracting(x -> x.pcLabel()).isEqualTo("Chrome · Windows");
        assertThat(AUDIT).anyMatch(a -> a.startsWith("UPDATE_SYSTEM_CONFIG|handoff-pairing:" + created.pairing().id()) && a.contains("HANDOFF_PAIR_REQUEST"))
                .anyMatch(a -> a.contains("HANDOFF_PAIR_CLAIM: pairing code claimed"))
                .anyMatch(a -> a.contains("device-link:" + l.id()) && a.contains("HANDOFF_PAIR_APPROVE"))
                .noneMatch(a -> a.contains(created.code()));
        assertThat(owner.queryForObject("select count(*) from platform.outbox_events where tenant_id = 'ten_ho1' and event_type = 'platform.handoff.device_linked' and aggregate_id = ?",
                Integer.class, l.id())).isEqualTo(1);
    }

    @Test
    void codeIsSingleUseAndExpires() {
        var c = ctx("ten_ho1", "clinician", "u-single", "f1");
        var p = svc.createPairing(c, pc(null));
        svc.claim(c, p.code(), "Phone", "203.0.113.3");
        assertThat(fail(() -> svc.claim(c, p.code(), "Phone", "203.0.113.3"))).isEqualTo(Kind.STATE_CONFLICT);   // single use
        svc.approve(c, p.pairing().id(), p.matchNumber());
        assertThat(fail(() -> svc.approve(c, p.pairing().id(), p.matchNumber()))).isEqualTo(Kind.STATE_CONFLICT);

        var q = svc.createPairing(c, pc(null));
        CLOCK.advance(Duration.ofSeconds(121));
        assertThat(svc.statusAt(svc.pairing(c, q.pairing().id(), null))).isEqualTo("expired");
        assertThat(fail(() -> svc.claim(c, q.code(), "Phone", "203.0.113.3"))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(fail(() -> svc.claim(c, "not-a-code!", "Phone", "203.0.113.3"))).isEqualTo(Kind.INVALID);
    }

    @Test
    void threeFailedClaimsBurnThePairing() {
        var c = ctx("ten_ho1", "clinician", "u-burn", "f1");
        var p = svc.createPairing(c, pc(null));
        String bad = p.code().startsWith("Z") ? "YYYYYYYY" : "ZZZZZZZZ";
        for (int i = 0; i < 3; i++) assertThat(fail(() -> svc.claim(c, bad, "Phone", "203.0.113.4"))).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.statusAt(svc.pairing(c, p.pairing().id(), null))).isEqualTo("burned");
        assertThat(fail(() -> svc.claim(c, p.code(), "Phone", "203.0.113.4"))).isEqualTo(Kind.STATE_CONFLICT);
    }

    @Test
    void anotherUserOrTenantCannotClaim() {
        var pcUser = ctx("ten_ho1", "clinician", "u-owner", "f1");
        var p = svc.createPairing(pcUser, pc(null));
        var otherUser = ctx("ten_ho1", "clinician", "u-intruder", "f1");
        var otherTenant = ctx("ten_ho2", "clinician", "u-owner", "f1");   // same actor id, other tenant: RLS hides the row
        assertThat(fail(() -> svc.claim(otherTenant, p.code(), "Phone", "203.0.113.5"))).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.pairing(otherTenant, p.pairing().id(), null))).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.claim(otherUser, p.code(), "Phone", "203.0.113.5"))).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.pairing(otherUser, p.pairing().id(), null))).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.approve(otherUser, p.pairing().id(), p.matchNumber()))).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.statusAt(svc.pairing(pcUser, p.pairing().id(), null))).isEqualTo("pending");
        // the intruder's attempts count as failed claims: the third burns the owner's pairing
        assertThat(fail(() -> svc.claim(otherUser, p.code(), "Phone", "203.0.113.5"))).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.claim(otherUser, p.code(), "Phone", "203.0.113.5"))).isEqualTo(Kind.NOT_FOUND);
        assertThat(svc.statusAt(svc.pairing(pcUser, p.pairing().id(), null))).isEqualTo("burned");
        assertThat(fail(() -> svc.claim(pcUser, p.code(), "Phone", "203.0.113.5"))).isEqualTo(Kind.STATE_CONFLICT);
    }

    @Test
    void wrongNumberBurnsAndDenyEndsThePairing() {
        var c = ctx("ten_ho1", "clinician", "u-number", "f1");
        var p = svc.createPairing(c, pc(null));
        svc.claim(c, p.code(), "Phone", "203.0.113.6");
        assertThat(fail(() -> svc.approve(c, p.pairing().id(), wrong(p.matchNumber())))).isEqualTo(Kind.UNPROCESSABLE);
        assertThat(svc.statusAt(svc.pairing(c, p.pairing().id(), null))).isEqualTo("burned");
        assertThat(fail(() -> svc.approve(c, p.pairing().id(), p.matchNumber()))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(svc.links(c)).isEmpty();
        assertThat(fail(() -> svc.approve(c, p.pairing().id(), 7))).isEqualTo(Kind.INVALID);

        var q = svc.createPairing(c, pc(null));
        svc.claim(c, q.code(), "Phone", "203.0.113.6");
        AUDIT.clear();
        assertThat(svc.statusAt(svc.deny(c, q.pairing().id()))).isEqualTo("denied");
        assertThat(AUDIT).anyMatch(a -> a.contains("HANDOFF_PAIR_DENY"));
        assertThat(fail(() -> svc.approve(c, q.pairing().id(), q.matchNumber()))).isEqualTo(Kind.STATE_CONFLICT);
    }

    @Test
    void transfersAreSingleUseExpireAndRecheckFacilityAccess() {
        var p = patient("ten_ho1", "f1");
        var c = ctx("ten_ho1", "clinician", "u-xfer", "f1");
        Link l = link(c);
        String draftId = java.util.UUID.randomUUID().toString();
        drafts.putForm(c, "encounter", draftId, p.id(), "history", "{\"chiefComplaint\":\"Synthetic\"}", null, null);
        AUDIT.clear();
        var in = new TransferInput(l.id(), "pc", "encounter", draftId, 1L, "history");
        var t = svc.send(c, in, "xfer-1");
        assertThat(svc.send(c, in, "xfer-1").id()).isEqualTo(t.id());   // idempotent replay
        assertThat(fail(() -> svc.send(c, new TransferInput(l.id(), "pc", "encounter", draftId, 1L, "exam"), "xfer-1"))).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(t.expiresAt()).isEqualTo(CLOCK.instant().plus(Duration.ofMinutes(5)));
        assertThat(svc.pending(c, "pc", null)).extracting(x -> x.id()).contains(t.id());
        assertThat(svc.pending(c, "phone", null)).extracting(x -> x.id()).doesNotContain(t.id());

        // the same user, now without access to f1: acceptance re-checks the resource's facility
        var moved = ctx("ten_ho1", "clinician", "u-xfer", "f2");
        assertThat(fail(() -> svc.accept(moved, t.id()))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> svc.accept(ctx("ten_ho1", "clinician", "u-other", "f1"), t.id()))).isEqualTo(Kind.NOT_FOUND);
        var accepted = svc.accept(c, t.id());
        assertThat(accepted.acceptedAt()).isNotNull();
        assertThat(accepted.step()).isEqualTo("history");
        assertThat(fail(() -> svc.accept(c, t.id()))).isEqualTo(Kind.STATE_CONFLICT);   // once
        assertThat(svc.pending(c, "pc", null)).extracting(x -> x.id()).doesNotContain(t.id());
        assertThat(AUDIT).anyMatch(a -> a.contains("HANDOFF_TRANSFER_SEND")).anyMatch(a -> a.contains("HANDOFF_TRANSFER_ACCEPT"));

        var t2 = svc.send(c, in, "xfer-2");
        CLOCK.advance(Duration.ofSeconds(301));
        assertThat(fail(() -> svc.accept(c, t2.id()))).isEqualTo(Kind.STATE_CONFLICT);

        // sending: no access to the resource, another user's draft, unknown resource
        assertThat(fail(() -> svc.send(moved, in, "xfer-3"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(fail(() -> svc.send(c, new TransferInput(l.id(), "pc", "progress_note", "missing", 1L, null), "xfer-4"))).isEqualTo(Kind.NOT_FOUND);
        var other = ctx("ten_ho1", "clinician", "u-other2", "f1");
        Link ol = link(other);
        assertThat(fail(() -> svc.send(other, new TransferInput(ol.id(), "pc", "encounter", draftId, 1L, null), "xfer-5"))).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.send(other, in, "xfer-6"))).isEqualTo(Kind.NOT_FOUND);   // someone else's link
        assertThat(fail(() -> svc.send(c, in, null))).isEqualTo(Kind.INVALID);
    }

    @Test
    void revocationEndsLinksTransfersAndLeases() {
        var p = patient("ten_ho1", "f1");
        var c = ctx("ten_ho1", "clinician", "u-revoke", "f1");
        Link l1 = link(c);
        Link l2 = link(c);
        String draftId = java.util.UUID.randomUUID().toString();
        drafts.putForm(c, "treatment", draftId, p.id(), null, "{}", null, null);
        var t = svc.send(c, new TransferInput(l1.id(), "phone", "treatment", draftId, 1L, null), "rv-1");
        AUDIT.clear();
        assertThat(svc.revoke(c, l1.id()).revokedAt()).isNotNull();
        assertThat(svc.revoke(c, l1.id()).revokedAt()).isNotNull();   // idempotent
        assertThat(AUDIT).anyMatch(a -> a.startsWith("LOGOUT|device-link:" + l1.id()) && a.contains("DEVICE_LINK_REVOKE"));
        assertThat(svc.activeLink(c, l1.id())).isEmpty();
        assertThat(svc.pending(c, "phone", null)).extracting(x -> x.id()).doesNotContain(t.id());
        assertThat(fail(() -> svc.accept(c, t.id()))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(fail(() -> svc.send(c, new TransferInput(l1.id(), "pc", "treatment", draftId, 1L, null), "rv-2"))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(fail(() -> drafts.lease(c, "treatment", draftId, l1.id(), "pc", false))).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> svc.revoke(ctx("ten_ho1", "clinician", "u-not-me", "f1"), l2.id()))).isEqualTo(Kind.NOT_FOUND);

        assertThat(svc.revokeAll(c)).isEqualTo(1);
        assertThat(svc.links(c)).isEmpty();
        assertThat(svc.revokeAll(c)).isZero();
        assertThat(owner.queryForObject("select revoke_reason from platform.device_link where id = ?::uuid", String.class, l2.id())).isEqualTo("sign_out");
    }

    @Test
    void linksExpireAfterTwelveHours() {
        var c = ctx("ten_ho1", "clinician", "u-expire", "f1");
        Link l = link(c);
        CLOCK.advance(Duration.ofHours(12).plusSeconds(1));
        assertThat(svc.links(c)).extracting(Link::id).doesNotContain(l.id());
        assertThat(svc.activeLink(c, l.id())).isEmpty();
    }

    @Test
    void draftsUseIfMatchAndTheLeaseIsTakenOverOnlyExplicitly() {
        var p = patient("ten_ho1", "f1");
        var c = ctx("ten_ho1", "clinician", "u-draft", "f1");
        Link l = link(c);
        String id = java.util.UUID.randomUUID().toString();
        assertThat(fail(() -> drafts.putForm(ctx("ten_ho1", "triage_nurse", "u-draft", "f1"), "encounter", id, p.id(), null, "{}", null, null))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> drafts.putForm(c, "encounter", id, p.id(), null, "{}", null, "1"))).isEqualTo(Kind.VERSION_CONFLICT);   // If-Match on a draft that does not exist
        assertThat(fail(() -> drafts.putForm(c, "encounter", id, null, null, "{}", null, null))).isEqualTo(Kind.INVALID);
        var v1 = drafts.putForm(c, "encounter", id, p.id(), "history", "{\"chiefComplaint\":\"Synthetic cough\"}", null, null);
        assertThat(v1.version()).isEqualTo(1);
        assertThat(v1.facilityId()).isEqualTo("f1");
        assertThat(fail(() -> drafts.putForm(c, "encounter", id, null, "exam", "{}", null, null))).isEqualTo(Kind.INVALID);       // If-Match required
        assertThat(fail(() -> drafts.putForm(c, "encounter", id, null, "exam", "{}", null, "\"7\""))).isEqualTo(Kind.VERSION_CONFLICT);
        var v2 = drafts.putForm(c, "encounter", id, null, "exam", "{\"chiefComplaint\":\"Synthetic cough\",\"exam\":\"clear\"}", null, "\"1\"");
        assertThat(v2.version()).isEqualTo(2);
        assertThat(v2.step()).isEqualTo("exam");
        assertThat(drafts.get(c, "encounter", id).formJson()).contains("clear");
        assertThat(fail(() -> drafts.get(ctx("ten_ho1", "clinician", "u-someone", "f1"), "encounter", id))).isEqualTo(Kind.NOT_FOUND);
        assertThat(fail(() -> drafts.get(ctx("ten_ho2", "clinician", "u-draft", "*"), "encounter", id))).isEqualTo(Kind.NOT_FOUND);   // RLS
        assertThat(fail(() -> drafts.putForm(c, "encounter", id, null, null, "{\"x\":\"" + "a".repeat(70_000) + "\"}", null, "2"))).isEqualTo(Kind.INVALID);

        // lease: the phone holds it; the PC is refused with the holder's label until it takes over (audited)
        var phone = drafts.lease(c, "encounter", id, l.id(), "phone", false);
        assertThat(phone.label()).isEqualTo("Synthetic phone");
        assertThat(drafts.lease(c, "encounter", id, l.id(), "phone", false).expiresAt()).isEqualTo(CLOCK.instant().plusSeconds(60));   // heartbeat renews
        assertThatThrownBy(() -> drafts.lease(c, "encounter", id, l.id(), "pc", false)).isInstanceOf(Failure.class).hasMessageContaining("Synthetic phone");
        AUDIT.clear();
        var pcLease = drafts.lease(c, "encounter", id, l.id(), "pc", true);
        assertThat(pcLease.label()).isEqualTo("Chrome · Windows");
        assertThat(AUDIT).anyMatch(a -> a.contains("HANDOFF_LEASE_TAKEOVER") && a.contains("from Synthetic phone"));
        assertThat(drafts.get(c, "encounter", id).lease().label()).isEqualTo("Chrome · Windows");
        CLOCK.advance(Duration.ofSeconds(61));
        assertThat(drafts.get(c, "encounter", id).lease()).isNull();
        drafts.lease(c, "encounter", id, l.id(), "phone", false);   // lapsed lease: no take-over needed

        var done = drafts.putForm(c, "encounter", id, null, "review", "{}", "submitted", "2");
        assertThat(done.status()).isEqualTo("submitted");
        assertThat(fail(() -> drafts.putForm(c, "encounter", id, null, null, "{}", null, "3"))).isEqualTo(Kind.STATE_CONFLICT);
    }

    @Test
    void progressNoteDraftReusesTheNoteVersion() {
        var p = patient("ten_ho1", "f1");
        var c = ctx("ten_ho1", "clinician", "u-note", "f1");
        Link l = link(c);
        var n = notes.writeNote(c, new NoteInput(p.id(), "soap", "Synthetic subjective", null, null, null), "note-1");
        var saved = drafts.putNote(c, n.id(), new NoteInput(null, "soap", "Synthetic subjective", "Synthetic objective", null, null), "objective", "1");
        assertThat(saved.version()).isEqualTo(2);
        assertThat(saved.step()).isEqualTo("objective");
        assertThat(fail(() -> drafts.putNote(c, n.id(), new NoteInput(null, "soap", "x", null, null, null), null, "1"))).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(fail(() -> drafts.putNote(ctx("ten_ho1", "clinician", "u-not-author", "f1"), n.id(), new NoteInput(null, "soap", "x", null, null, null), null, "2")))
                .isEqualTo(Kind.UNPROCESSABLE);
        assertThat(drafts.get(c, "progress_note", n.id()).formJson()).contains("Synthetic objective");
        assertThat(notes.note(c, n.id()).objective()).isEqualTo("Synthetic objective");
        drafts.lease(c, "progress_note", n.id(), l.id(), "phone", false);
        var t = svc.send(c, new TransferInput(l.id(), "pc", "progress_note", n.id(), 2L, "objective"), "note-x");
        assertThat(svc.accept(c, t.id()).resourceVersion()).isEqualTo(2);
        notes.sign(c, n.id(), "2");
        assertThat(fail(() -> drafts.putNote(c, n.id(), new NoteInput(null, "soap", "x", null, null, null), null, "3"))).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(fail(() -> drafts.lease(c, "progress_note", n.id(), l.id(), "pc", true))).isEqualTo(Kind.STATE_CONFLICT);
    }

    @Test
    void rateLimits() {
        var c = ctx("ten_ho1", "clinician", "u-rate", "f1");
        for (int i = 0; i < 5; i++) limited.createPairing(c, pc(null));
        assertThatThrownBy(() -> limited.createPairing(c, pc(null))).isInstanceOf(RateLimitedException.class);
        limited.createPairing(ctx("ten_ho1", "clinician", "u-rate-2", "f1"), pc(null));   // per user
        var phone = ctx("ten_ho1", "clinician", "u-rate-phone", "f1");
        for (int i = 0; i < 10; i++) fail(() -> limited.claim(phone, "ZZZZZZZZ", "Phone", "192.0.2.50"));
        assertThatThrownBy(() -> limited.claim(phone, "ZZZZZZZZ", "Phone", "192.0.2.50")).isInstanceOf(RateLimitedException.class);
        assertThat(fail(() -> limited.claim(phone, "ZZZZZZZZ", "Phone", "192.0.2.51"))).isEqualTo(Kind.NOT_FOUND);   // per IP
        CLOCK.advance(Duration.ofMinutes(10));
        limited.createPairing(c, pc(null));
    }

    @Test
    void rolesRlsAndNoDeleteGrant() {
        assertThat(fail(() -> svc.createPairing(ctx("ten_ho1", "cashier", "u-cash", "f1"), pc(null)))).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> svc.links(ctx("ten_ho1", "patient", "u-pt", "f1")))).isEqualTo(Kind.FORBIDDEN);
        for (String r : List.of("admin", "clinician", "triage_nurse", "pharmacist", "lab_technician", "radiographer")) svc.links(ctx("ten_ho1", r, "u-" + r, "f1"));
        for (String t : List.of("platform.handoff_pairing", "platform.device_link", "platform.handoff_transfer", "outpatient_clinical.clinical_draft")) {
            assertThat(owner.queryForObject("select has_table_privilege('opes_app', ?, 'DELETE')", Boolean.class, t)).as(t).isFalse();
            assertThat(owner.queryForObject("select relforcerowsecurity from pg_class where oid = ?::regclass", Boolean.class, t)).as(t).isTrue();
        }
        var c = ctx("ten_ho1", "clinician", "u-rls", "f1");
        Link l = link(c);
        var sameActorOtherTenant = ctx("ten_ho2", "clinician", "u-rls", "f1");
        assertThat(svc.links(sameActorOtherTenant)).isEmpty();
        assertThat(fail(() -> svc.revoke(sameActorOtherTenant, l.id()))).isEqualTo(Kind.NOT_FOUND);
        // without a tenant bound, the app role sees nothing
        assertThat(app.queryForObject("select count(*) from platform.device_link", Integer.class)).isZero();
    }

    @Test
    void userAgentParsing() {
        assertThat(UserAgents.parse(CHROME).label()).isEqualTo("Chrome · Windows");
        assertThat(UserAgents.parse("Mozilla/5.0 (Macintosh; Intel Mac OS X 14_0) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15").label()).isEqualTo("Safari · macOS");
        assertThat(UserAgents.parse("Mozilla/5.0 (X11; Linux x86_64; rv:120.0) Gecko/20100101 Firefox/120.0").label()).isEqualTo("Firefox · Linux");
        assertThat(UserAgents.parse("Mozilla/5.0 (Windows NT 10.0) Chrome/130.0 Safari/537.36 Edg/130.0").browser()).isEqualTo("Edge");
        assertThat(UserAgents.parse(null).label()).isEqualTo("Browser · Unknown OS");
        assertThat(HandoffService.normalize("abcd-efgh")).isEqualTo("ABCDEFGH");
        assertThat(HandoffService.normalize("0oIl-1234")).isEqualTo("00111234");
        assertThat(HandoffService.normalize("ABCDEFGU")).isNull();   // U is not Crockford
        assertThat(HandoffService.normalize("ABC")).isNull();
    }

    @Test
    void httpLayer() throws Exception {
        TenantContextHolder.set(ctx("ten_ho3", "clinician", "u-h", "*"));
        mvc.perform(post("/api/v1/platform/handoff/pairings")).andExpect(status().isNotFound());   // flag OFF
        mvc.perform(get("/api/v1/outpatient-clinical/encounters/x/draft")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_ho1", "cashier", "u-h", "f1"));
        mvc.perform(post("/api/v1/platform/handoff/pairings/claim").contentType(MediaType.APPLICATION_JSON).content("not json")).andExpect(status().isForbidden());   // role before body
        mvc.perform(post("/api/v1/platform/handoff/transfers").contentType(MediaType.APPLICATION_JSON).content("not json")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_ho1", "pharmacist", "u-h", "f1"));
        mvc.perform(put("/api/v1/outpatient-clinical/encounters/x/draft").contentType(MediaType.APPLICATION_JSON).content("not json")).andExpect(status().isForbidden());

        var c = ctx("ten_ho1", "clinician", "u-http", "f1");
        TenantContextHolder.set(c);
        var res = mvc.perform(post("/api/v1/platform/handoff/pairings").header("User-Agent", CHROME)).andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store")).andExpect(jsonPath("$.code").isString()).andExpect(jsonPath("$.pc.label").value("Chrome · Windows"))
                .andExpect(jsonPath("$.matchNumber").isNumber()).andReturn().getResponse().getContentAsString();
        var json = tools.jackson.databind.json.JsonMapper.builder().build().readTree(res);
        String pid = json.get("pairingId").asString(), code = json.get("code").asString();
        int number = json.get("matchNumber").asInt();
        mvc.perform(get("/api/v1/platform/handoff/pairings/" + pid)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("pending"));
        mvc.perform(post("/api/v1/platform/handoff/pairings/claim").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"" + code + "\",\"deviceLabel\":\"Synthetic iPhone\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.choices.length()").value(3)).andExpect(jsonPath("$.pc.browser").value("Chrome"));
        mvc.perform(post("/api/v1/platform/handoff/pairings/" + pid + "/approve").contentType(MediaType.APPLICATION_JSON).content("{\"number\":\"12\"}")).andExpect(status().isBadRequest());
        String link = tools.jackson.databind.json.JsonMapper.builder().build().readTree(mvc.perform(post("/api/v1/platform/handoff/pairings/" + pid + "/approve")
                .contentType(MediaType.APPLICATION_JSON).content("{\"number\":" + number + "}")).andExpect(status().isOk()).andExpect(jsonPath("$.phoneLabel").value("Synthetic iPhone"))
                .andReturn().getResponse().getContentAsString()).get("linkId").asString();
        mvc.perform(get("/api/v1/platform/handoff/links")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].linkId").value(link));

        var p = patient("ten_ho1", "f1");
        String did = java.util.UUID.randomUUID().toString();
        mvc.perform(put("/api/v1/outpatient-clinical/encounters/" + did + "/draft").contentType(MediaType.APPLICATION_JSON)
                .content("{\"patientId\":\"" + p.id() + "\",\"step\":\"history\",\"form\":{\"chiefComplaint\":\"Synthetic\"}}"))
                .andExpect(status().isCreated()).andExpect(header().string("ETag", "\"1\"")).andExpect(jsonPath("$.form.chiefComplaint").value("Synthetic"));
        mvc.perform(put("/api/v1/outpatient-clinical/encounters/" + did + "/draft").header("If-Match", "\"9\"").contentType(MediaType.APPLICATION_JSON).content("{\"form\":{}}"))
                .andExpect(status().isPreconditionFailed());
        mvc.perform(post("/api/v1/outpatient-clinical/encounters/" + did + "/draft/lease").contentType(MediaType.APPLICATION_JSON)
                .content("{\"deviceLinkId\":\"" + link + "\",\"device\":\"pc\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.deviceLabel").value("Chrome · Windows"));
        mvc.perform(get("/api/v1/outpatient-clinical/encounters/" + did + "/draft")).andExpect(status().isOk()).andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.lease.device").value("pc"));
        mvc.perform(post("/api/v1/platform/handoff/transfers").header("Idempotency-Key", "http-x").contentType(MediaType.APPLICATION_JSON)
                .content("{\"linkId\":\"" + link + "\",\"target\":\"phone\",\"resource\":{\"type\":\"encounter\",\"id\":\"" + did + "\",\"version\":1},\"step\":\"history\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.resource.type").value("encounter"));
        mvc.perform(get("/api/v1/platform/handoff/transfers/pending").param("target", "phone")).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(post("/api/v1/platform/handoff/links/revocation-all")).andExpect(status().isOk()).andExpect(jsonPath("$.revoked").value(1));
    }
}
