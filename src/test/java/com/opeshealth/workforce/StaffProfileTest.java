package com.opeshealth.workforce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.platform.infrastructure.push.JdbcNotificationSources;
import com.opeshealth.workforce.api.StaffProfilesController;
import com.opeshealth.workforce.api.WorkforceProblemAdvice;
import com.opeshealth.workforce.application.PhotoSanitizer;
import com.opeshealth.workforce.application.StaffIdDirectory;
import com.opeshealth.workforce.application.StaffProfileService;
import com.opeshealth.workforce.application.StaffService;
import com.opeshealth.workforce.application.StaffService.EmployeeInput;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.StaffProfile.Education;
import com.opeshealth.workforce.domain.StaffProfile.Work;
import com.opeshealth.workforce.domain.Staff.*;
import com.opeshealth.workforce.infrastructure.JdbcStaffIdDirectory;
import com.opeshealth.workforce.infrastructure.JdbcStaffProfileRepository;
import com.opeshealth.workforce.infrastructure.JdbcWorkforceRepository;
import com.opeshealth.workforce.infrastructure.OutboxWorkforceEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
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

/** Staff IDs + profiles on real PostgreSQL as the NOBYPASSRLS app role (synthetic data only). */
class StaffProfileTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app, owner;
    private static RlsTenantScopedTransactions tx;
    private static StaffService staff;
    private static StaffProfileService prof;
    private static StaffIdDirectory dir;
    private static MockMvc mvc;
    private static final List<String> audits = new ArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(StaffProfileTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        // backfill: migrate to just before V60580, insert legacy staff, then finish
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).target("60550").load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE sp_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_s' || g, 'S' || g FROM generate_series(1, 6) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_s5','api.workforce',true)");
            s.execute("SELECT set_config('app.tenant_id', 'ten_s1', false)");
            for (int i = 1; i <= 3; i++)
                s.execute("insert into workforce.staff_employee (tenant_id, id, employee_number, full_name, role, system_app_role, department, contract_type, onmc_license_number, hire_date, phone, email, status, annual_leave_days_remaining, created_by_actor, created_at) "
                        + "values ('ten_s1', 'legacy-" + i + "', 'EMP-2020-00" + i + "', 'Legacy " + i + "', '" + (i == 3 ? "Triage Nurse" : "Head Pharmacist") + "', 'clinician', 'Pharmacy', 'Permanent (CDI)', 'L', '2020-01-01', 'p', 'a@b.cd', 'active', 0, 'seed', now() + interval '" + i + " second')");
            s.execute("SELECT set_config('app.tenant_id', '', false)");
        }
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        owner = new JdbcTemplate(pg.getPostgresDatabase());
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("sp_login", "postgres"), "sp_login", "x");
        app = new JdbcTemplate(ds);
        var tm = new DataSourceTransactionManager(ds);
        tx = new RlsTenantScopedTransactions(tm, app);
        var idem = new JdbcIdempotencyKeys(app);
        staff = new StaffService(tx, new JdbcWorkforceRepository(app), new OutboxWorkforceEvents(app), idem, Clock.systemUTC());
        prof = new StaffProfileService(tx, new JdbcStaffProfileRepository(app), idem, Clock.systemUTC()).withAudit((c, f, a, id, d) -> audits.add(a + "|" + id + "|" + d));
        dir = new JdbcStaffIdDirectory(app, tm);
        mvc = MockMvcBuilders.standaloneSetup(new StaffProfilesController(prof, new JdbcTenantFeatureFlags(tx, app))).setControllerAdvice(new WorkforceProblemAdvice()).build();
    }

    @AfterAll static void stop() throws Exception { pg.close(); }
    @AfterEach void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String t, String role, String actor, String... fac) { return new TenantContext(t, Set.of(fac.length == 0 ? "*" : fac[0]), actor, Set.of(role), false); }
    private static EmployeeInput emp(String name, Role role, String facility, String code) {
        return new EmployeeInput(facility, name, role, SystemRole.CLINICIAN, Department.CLINICAL_OPD, Contract.PERMANENT_CDI, "LIC-SYN-1", LocalDate.of(2030, 1, 1), LocalDate.of(2024, 3, 1), "+237600000000",
                "staff@example.org", Lifecycle.ACTIVE, null, null, 0, null, null, code);
    }
    private static WorkforceException fail(Runnable r) {
        try { r.run(); } catch (WorkforceException e) { return e; }
        throw new AssertionError("expected WorkforceException");
    }
    private static void link(String t, String emp, String subject) {
        tx.execute(ctx(t, "admin", "a"), () -> app.update("insert into workforce.employee_login_link (tenant_id, employee_id, subject_id, linked_at, linked_by) values (?,?,?,now(),'a')", t, emp, subject));
    }
    private static byte[] png(int w, int h) throws Exception {
        var out = new ByteArrayOutputStream(); ImageIO.write(new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB), "png", out); return out.toByteArray();
    }

    @Test
    void backfillIssuesPerPrefixIdsOldestFirst() {
        var a = ctx("ten_s1", "admin", "a");
        assertThat(staff.get(a, "legacy-1").staffId()).isEqualTo("PHARM-000001");
        assertThat(staff.get(a, "legacy-2").staffId()).isEqualTo("PHARM-000002");
        assertThat(staff.get(a, "legacy-3").staffId()).isEqualTo("NURS-000001");
        assertThat(staff.onboard(a, emp("New Pharm", Role.HEAD_PHARMACIST, null, null), "k1").staffId()).isEqualTo("PHARM-000003");   // continues the counter
    }

    @Test
    void issuancePerPrefixPerTenantUniqueImmutableAndTenantPrefixes() {
        var a = ctx("ten_s2", "hr_payroll", "hr");
        assertThat(staff.onboard(a, emp("Doc A", Role.SENIOR_CLINICIAN, null, null), "a1").staffId()).isEqualTo("DOC-000001");
        assertThat(staff.onboard(a, emp("Lab A", Role.LAB_SCIENTIST, null, null), "a2").staffId()).isEqualTo("LAB-000001");
        assertThat(staff.onboard(a, emp("Rad A", Role.SENIOR_CLINICIAN, null, "radiographer"), "a3").staffId()).isEqualTo("RAD-000001");
        assertThat(staff.onboard(a, emp("Cash", Role.BILLING_CASHIER, null, null), "a4").staffId()).isEqualTo("CASH-000001");
        assertThat(staff.onboard(a, emp("HR", Role.COMMUNITY_AGENT, null, "hr_payroll"), "a5").staffId()).isEqualTo("HR-000001");
        assertThat(staff.onboard(a, emp("Agent", Role.COMMUNITY_AGENT, null, null), "a6").staffId()).isEqualTo("STF-000001");
        assertThat(staff.onboard(a, emp("Doc B", Role.MEDICAL_DIRECTOR, null, null), "a7").staffId()).isEqualTo("DOC-000002");
        // other tenant starts at 1
        assertThat(staff.onboard(ctx("ten_s3", "admin", "x"), emp("Doc C", Role.SENIOR_CLINICIAN, null, null), "b1").staffId()).isEqualTo("DOC-000001");
        // per-tenant prefix applies to new IDs only
        // If-Match: 0 while the role uses the built-in default; a stale version is 412; Idempotency-Key replays
        assertThat(fail(() -> prof.setPrefix(a, "clinician", "MED", 3, null)).kind()).isEqualTo(Kind.VERSION_CONFLICT);
        prof.setPrefix(ctx("ten_s2", "admin", "a"), "clinician", "MED", 0, "px1");
        assertThat(prof.setPrefix(ctx("ten_s2", "admin", "a"), "clinician", "MED", 0, "px1")).anyMatch(p -> p.roleCode().equals("clinician") && p.version() == 1);   // replay
        assertThat(fail(() -> prof.setPrefix(a, "clinician", "MDX", 0, "px1")).kind()).isEqualTo(Kind.IDEMPOTENCY_CONFLICT);
        assertThat(fail(() -> prof.setPrefix(a, "clinician", "MDX", 0, null)).kind()).as("stale").isEqualTo(Kind.VERSION_CONFLICT);
        var c = staff.onboard(a, emp("Doc D", Role.SENIOR_CLINICIAN, null, null), "a8");
        assertThat(c.staffId()).isEqualTo("MED-000001");
        assertThat(prof.prefixes(a)).anyMatch(p -> p.roleCode().equals("clinician") && p.prefix().equals("MED") && p.custom());
        // immutable, unique
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("update workforce.staff_employee set staff_id = 'DOC-000099' where id = ?", c.id()))).hasMessageContaining("immutable");
        assertThatThrownBy(() -> tx.execute(a, () -> app.update("insert into workforce.staff_employee (tenant_id, id, employee_number, full_name, role, system_app_role, department, contract_type, onmc_license_number, hire_date, phone, email, status, annual_leave_days_remaining, created_by_actor, created_at, staff_id) "
                + "values ('ten_s2','dup','E-DUP','Dup','Senior Clinician','clinician','Pharmacy','Permanent (CDI)','L','2020-01-01','p','a@b.cd','active',0,'x',now(),'DOC-000001')"))).isInstanceOf(Exception.class);
        // search by staff ID
        assertThat(staff.list(a, null, null, "lab-0000", null, 10).items()).extracting(Employee::fullName).containsExactly("Lab A");
        // department change keeps the ID and is recorded
        var v = prof.get(a, c.id()).profile().version();
        prof.updateAdmin(a, c.id(), v, new StaffProfileService.AdminInput("Pharmacy", "Pharmacology", null, null, null, null, "pharmacist"), null);
        assertThat(staff.get(a, c.id()).staffId()).isEqualTo("MED-000001");
        assertThat(prof.history(a, c.id())).singleElement().satisfies(h -> {
            assertThat(h.fromDepartment()).isEqualTo("Clinical OPD"); assertThat(h.toDepartment()).isEqualTo("Pharmacy"); assertThat(h.toRoleCode()).isEqualTo("pharmacist");
        });
        assertThat(audits).anyMatch(s -> s.startsWith("UPDATE_STAFF|" + c.id()) && s.contains("kept"));
        // RLS: another tenant sees nothing
        assertThat(tx.execute(ctx("ten_s4", "admin", "z"), () -> app.queryForObject("select count(*) from workforce.staff_employee", Integer.class))).isZero();
        assertThat(tx.execute(ctx("ten_s4", "admin", "z"), () -> app.queryForObject("select count(*) from workforce.staff_id_prefix", Integer.class))).isZero();
    }

    @Test
    void visibilitySelfEditIfMatchAuditAndLoginResolution() {
        String t = "ten_s5";
        var hr = ctx(t, "hr_payroll", "hr-1");
        var me = staff.onboard(hr, emp("Self Nurse", Role.TRIAGE_NURSE, "f1", null), "m1");
        var other = staff.onboard(hr, emp("Colleague", Role.HEAD_PHARMACIST, "f1", null), "m2");
        var far = staff.onboard(hr, emp("Far Away", Role.HEAD_PHARMACIST, "f9", null), "m3");
        link(t, me.id(), "sub-me");
        link(t, other.id(), "sub-other");
        var nurse = ctx(t, "triage_nurse", "sub-me", "f1");
        var colleague = ctx(t, "pharmacist", "sub-other", "f1");
        prof.updateAdmin(hr, me.id(), 0, new StaffProfileService.AdminInput(null, "Emergency", LocalDate.of(1990, 5, 5), "LIC-SYN-9", "Synthetic Council", LocalDate.of(2027, 1, 1), null), null);
        // self full
        var mine = prof.me(nurse);
        assertThat(mine.full()).isTrue();
        assertThat(mine.profile().dateOfBirth()).isEqualTo(LocalDate.of(1990, 5, 5));
        assertThat(mine.person().licenseNumber()).isEqualTo("LIC-SYN-9");
        // colleague: card only
        var card = prof.get(colleague, me.id());
        assertThat(card.full()).isFalse();
        // other facility: 404
        assertThat(fail(() -> prof.get(colleague, far.id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(prof.cards(colleague, "nurse", 10)).extracting(v -> v.person().employeeId()).containsExactly(me.id());
        // self edit with If-Match
        long v = mine.profile().version();
        var upd = prof.updateSelf(nurse, v, new StaffProfileService.SelfInput("Synthetic bio", List.of(new Education("BSc Nursing", "Test School", 2012)),
                List.of(new Work("Test Clinic", "Nurse", "2013-01", null)), List.of("English", "French"), 10), "s1");
        assertThat(upd.profile().about()).isEqualTo("Synthetic bio");
        assertThat(fail(() -> prof.updateSelf(nurse, v, new StaffProfileService.SelfInput("again", null, null, null, null), "s2")).kind()).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(prof.updateSelf(nurse, v, new StaffProfileService.SelfInput("Synthetic bio", List.of(new Education("BSc Nursing", "Test School", 2012)),
                List.of(new Work("Test Clinic", "Nurse", "2013-01", null)), List.of("English", "French"), 10), "s1").profile().version()).isEqualTo(upd.profile().version());   // replay
        assertThat(fail(() -> prof.updateSelf(nurse, upd.profile().version(), new StaffProfileService.SelfInput("x".repeat(1001), null, null, null, null), null)).kind()).isEqualTo(Kind.INVALID);
        assertThat(audits).anyMatch(s -> s.startsWith("UPDATE_STAFF|" + me.id() + "|Updated own"));
        // staff cannot use admin edit
        assertThat(fail(() -> prof.updateAdmin(nurse, me.id(), upd.profile().version(), new StaffProfileService.AdminInput(null, null, null, null, null, null, null), null)).kind()).isEqualTo(Kind.FORBIDDEN);
        // login by staff ID (pre-auth)
        assertThat(dir.resolve(t, " " + me.staffId().toLowerCase() + " ")).contains(new StaffIdDirectory.StaffLogin(t, me.staffId(), "sub-me"));
        assertThat(dir.resolve(t, me.staffId().replace("-", "").toLowerCase())).isPresent();   // without dash
        assertThat(dir.resolve(t, far.staffId())).isEmpty();                           // not linked
        assertThat(dir.resolve(t, "DROP TABLE")).isEmpty();
        assertThat(dir.resolve(null, me.staffId())).as("no tenant hint: nothing").isEmpty();
        assertThat(dir.resolve("ten_s1", me.staffId())).as("same ID, other tenant").isEmpty();
        assertThat(dir.resolve("x' or '1'='1", me.staffId())).isEmpty();
        // the same staff ID issued in another tenant resolves per tenant hint (unique per tenant, never ambiguous)
        var twin = staff.onboard(ctx("ten_s6", "hr_payroll", "hr-6"), emp("Twin Nurse", Role.TRIAGE_NURSE, "f1", null), "t1");
        assertThat(twin.staffId()).isEqualTo(me.staffId());
        link("ten_s6", twin.id(), "sub-twin");
        assertThat(dir.resolve("ten_s6", me.staffId())).contains(new StaffIdDirectory.StaffLogin("ten_s6", me.staffId(), "sub-twin"));
        assertThat(dir.resolve(t, me.staffId())).contains(new StaffIdDirectory.StaffLogin(t, me.staffId(), "sub-me"));
        // no policy opens the rows to the application role: neither the old GUC nor the resolver's own GUC exposes anything without a tenant binding
        try (java.sql.Connection c = app.getDataSource().getConnection(); java.sql.Statement st = c.createStatement()) {
            st.execute("select set_config('app.staff_id_lookup', '" + me.staffId() + "', false), set_config('app.staff_id_resolve', '" + t + "|" + me.staffId() + "', false)");
            for (String table : List.of("workforce.staff_employee", "workforce.employee_login_link"))
                try (java.sql.ResultSet rs = st.executeQuery("select count(*) from " + table)) { rs.next(); assertThat(rs.getInt(1)).as(table).isZero(); }
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException(e);
        }
        assertThat(owner.queryForObject("select count(*) from pg_policy where polname = 'staff_id_auth_lookup'", Integer.class)).isZero();
        // outbox event for the Keycloak attribute sync
        assertThat(owner.queryForObject("select count(*) from platform.outbox_events where event_type = 'workforce.staff_login.linked' and payload->>'staffId' = ? and tenant_id = ?", Integer.class, me.staffId(), t)).isEqualTo(1);
        // licence expiry reminder: nothing without a window, HR notified with one
        var src = new JdbcNotificationSources(app);
        assertThat(tx.execute(hr, () -> src.after(t, "license_expiry", null, null, 10, Instant.parse("2026-12-15T00:00:00Z")))).isEmpty();
        assertThat(prof.reminderSettings(hr).version()).isZero();
        assertThat(prof.setReminderDays(hr, 30, 0, "rd1").version()).isEqualTo(1);
        assertThat(prof.setReminderDays(hr, 30, 0, "rd1").version()).as("replay").isEqualTo(1);
        assertThat(fail(() -> prof.setReminderDays(hr, 45, 0, null)).kind()).isEqualTo(Kind.VERSION_CONFLICT);
        var items = tx.execute(hr, () -> src.after(t, "license_expiry", null, null, 10, Instant.parse("2026-12-15T00:00:00Z")));
        assertThat(items).singleElement().satisfies(i -> assertThat(i.signals().get(0).messageKey()).isEqualTo("staff.license_expiring"));
    }

    @Test
    void photoValidationStripsMetadataAndIsServedOnlyWithinScope() throws Exception {
        assertThatThrownBy(() -> PhotoSanitizer.sanitize("image/gif", new byte[]{1, 2, 3})).isInstanceOf(PhotoSanitizer.PhotoRejected.class);
        assertThatThrownBy(() -> PhotoSanitizer.sanitize("image/jpeg", png(4, 4))).hasMessageContaining("not a JPEG");
        assertThatThrownBy(() -> PhotoSanitizer.sanitize("image/png", new byte[PhotoSanitizer.MAX_BYTES + 1])).hasMessageContaining("2 MB");
        assertThatThrownBy(() -> PhotoSanitizer.sanitize("image/png", png(5000, 1))).hasMessageContaining("pixels");
        // JPEG with an EXIF APP1 segment: re-encoded output has none
        var bos = new ByteArrayOutputStream(); ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "jpeg", bos);
        byte[] j = bos.toByteArray();
        byte[] exif = {(byte) 0xFF, (byte) 0xE1, 0, 16, 'E', 'x', 'i', 'f', 0, 0, 'G', 'P', 'S', '-', 'S', 'Y', 'N', 0};
        byte[] withExif = new byte[j.length + exif.length];
        System.arraycopy(j, 0, withExif, 0, 2); System.arraycopy(exif, 0, withExif, 2, exif.length); System.arraycopy(j, 2, withExif, 2 + exif.length, j.length - 2);
        byte[] clean = PhotoSanitizer.sanitize("image/jpeg", withExif).bytes();
        assertThat(new String(clean, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain("Exif").doesNotContain("GPS-SYN");

        String t = "ten_s5";
        var hr = ctx(t, "admin", "hr-2");
        var e = staff.onboard(hr, emp("Photo Person", Role.LAB_SCIENTIST, "f2", null), "p1");
        link(t, e.id(), "sub-photo");
        // role before body: no-role caller gets 403 with a garbage body
        TenantContextHolder.set(ctx(t, "patient", "pt"));
        mvc.perform(put("/api/v1/workforce/staff-profiles/me/photo").contentType("image/png").content("junk")).andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/workforce/staff-profiles/" + e.id() + "/admin").contentType(MediaType.APPLICATION_JSON).content("{bad")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx(t, "radiographer", "sub-photo", "f2"));
        mvc.perform(put("/api/v1/workforce/staff-profiles/me/photo").contentType("image/png").content(png(6, 6))).andExpect(status().isBadRequest());   // If-Match required
        mvc.perform(put("/api/v1/workforce/staff-profiles/me/photo").header("If-Match", "\"0\"").contentType("image/gif").content(new byte[]{'G', 'I', 'F'})).andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/workforce/staff-profiles/me/photo").header("If-Match", "\"0\"").contentType("image/png").content(png(6, 6))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/workforce/staff-profiles/me/photo")).andExpect(status().isOk()).andExpect(r -> assertThat(r.getResponse().getContentType()).isEqualTo("image/png"));
        TenantContextHolder.set(ctx(t, "clinician", "someone", "f9"));
        mvc.perform(get("/api/v1/workforce/staff-profiles/" + e.id() + "/photo")).andExpect(status().isNotFound());   // other facility
        mvc.perform(get("/api/v1/workforce/staff-profiles/" + e.id())).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx(t, "clinician", "someone", "f2"));
        mvc.perform(get("/api/v1/workforce/staff-profiles/" + e.id())).andExpect(status().isOk())
                .andExpect(r -> assertThat(r.getResponse().getContentAsString()).contains("\"full\":false").contains("\"dateOfBirth\":null").contains("\"licenseNumber\":null").contains(e.staffId()));
        // a colleague (same facility, not HR) is refused BEFORE the image is decoded: 403, never a decoding error
        mvc.perform(put("/api/v1/workforce/staff-profiles/" + e.id() + "/photo").header("If-Match", "\"1\"").contentType("image/png").content("junk")).andExpect(status().isForbidden());
        // HR settings and prefixes need If-Match and return an ETag
        TenantContextHolder.set(ctx(t, "hr_payroll", "hr-x", "f2"));
        mvc.perform(put("/api/v1/workforce/staff-profile-settings").contentType("application/json").content("{\"licenseReminderDays\":20}")).andExpect(status().isBadRequest());
        String etag = mvc.perform(get("/api/v1/workforce/staff-profile-settings")).andExpect(status().isOk()).andReturn().getResponse().getHeader("ETag");
        long cur = Long.parseLong(etag.replace("\"", ""));
        mvc.perform(put("/api/v1/workforce/staff-profile-settings").header("If-Match", etag).header("Idempotency-Key", "set-1").contentType("application/json")
                .content("{\"licenseReminderDays\":20}")).andExpect(status().isOk()).andExpect(r -> assertThat(r.getResponse().getHeader("ETag")).isEqualTo("\"" + (cur + 1) + "\""));
        mvc.perform(put("/api/v1/workforce/staff-profile-settings").header("If-Match", etag).contentType("application/json").content("{\"licenseReminderDays\":25}"))
                .andExpect(status().isConflict());   // workforce maps a stale version to 409
        mvc.perform(put("/api/v1/workforce/staff-id-prefixes/cashier").contentType("application/json").content("{\"prefix\":\"CSH\"}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/workforce/staff-id-prefixes/cashier").header("If-Match", "\"0\"").contentType("application/json").content("{\"prefix\":\"CSH\"}"))
                .andExpect(status().isOk()).andExpect(r -> assertThat(r.getResponse().getHeader("ETag")).isEqualTo("\"1\""));
    }
}
