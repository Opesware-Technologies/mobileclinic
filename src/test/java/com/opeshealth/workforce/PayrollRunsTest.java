package com.opeshealth.workforce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import com.opeshealth.workforce.api.PayrollRunsController;
import com.opeshealth.workforce.api.PayslipAdjustmentsController;
import com.opeshealth.workforce.api.PayslipsController;
import com.opeshealth.workforce.api.WorkforceProblemAdvice;
import com.opeshealth.workforce.application.PayrollRunService;
import com.opeshealth.workforce.application.PayrollRunService.AdjustmentInput;
import com.opeshealth.workforce.application.PayrollRunService.RunInput;
import com.opeshealth.workforce.application.StaffService;
import com.opeshealth.workforce.application.StaffService.EmployeeInput;
import com.opeshealth.workforce.application.StaffService.PayslipInput;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.CameroonPayroll;
import com.opeshealth.workforce.domain.PayrollRuns.AdjustmentKind;
import com.opeshealth.workforce.domain.PayrollRuns.AdjustmentType;
import com.opeshealth.workforce.domain.Staff.*;
import com.opeshealth.workforce.infrastructure.JdbcWorkforceRepository;
import com.opeshealth.workforce.infrastructure.OutboxWorkforceEvents;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.time.LocalDate;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Payroll runs and draft adjustments (V60420) on real PostgreSQL as the NOBYPASSRLS app role. Synthetic people and amounts only. */
class PayrollRunsTest {
    private static EmbeddedPostgres pg;
    private static JdbcTemplate app;
    private static RlsTenantScopedTransactions tx;
    private static StaffService staff;
    private static PayrollRunService runs;
    private static MockMvc mvc;
    private static final List<String> AUDIT = new CopyOnWriteArrayList<>();
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Clock CLOCK = Clock.systemUTC();

    @BeforeAll
    static void start() throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(PayrollRunsTest.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE pr_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT 'ten_r' || g, 'R' || g FROM generate_series(1, 9) g");
            s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('ten_r9','api.workforce',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("pr_login", "postgres"), "pr_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        var flags = new JdbcTenantFeatureFlags(tx, app);
        var repo = new JdbcWorkforceRepository(app);
        var idem = new JdbcIdempotencyKeys(app);
        staff = new StaffService(tx, repo, new OutboxWorkforceEvents(app), idem, CLOCK).withPayrollParameters(PayrollFixtures.port());
        runs = new PayrollRunService(tx, repo, new OutboxWorkforceEvents(app), idem, CLOCK, PayrollFixtures.port()).withAudit((c, f, action, id, details) -> AUDIT.add(action + "|" + c.actorId() + "|" + id + "|" + details));
        mvc = MockMvcBuilders.standaloneSetup(new PayrollRunsController(runs, flags), new PayslipAdjustmentsController(runs, flags), new PayslipsController(staff, flags))
                .setControllerAdvice(new WorkforceProblemAdvice()).build();
    }

    @AfterAll
    static void stop() throws Exception { pg.close(); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String tenant, String role, String actor) { return new TenantContext(tenant, Set.of("*"), actor, Set.of(role), false); }
    private static void as(String tenant, String role, String actor) { TenantContextHolder.set(ctx(tenant, role, actor)); }

    private static EmployeeInput emp(String name) {
        return new EmployeeInput(null, name, Role.SENIOR_CLINICIAN, SystemRole.CLINICIAN, Department.CLINICAL_OPD, Contract.PERMANENT_CDI, "ONMC-1", LocalDate.of(2030, 1, 1), LocalDate.of(2024, 3, 1), "+237600000999",
                "synthetic@example.org", Lifecycle.ACTIVE, null, null, 21, null, "CNPS-SYN");
    }

    private static Payslip slip(TenantContext hr, String employeeId, String period, long base, String key) {
        return staff.generate(hr, new PayslipInput(employeeId, period, base, 20_000, 15_000, 30_000, "Bank Transfer (Virement)"), key);
    }

    private static WorkforceException fail(Runnable r) {
        try { r.run(); } catch (WorkforceException e) { return e; }
        throw new AssertionError("expected WorkforceException");
    }

    private static <T> T inTx(TenantContext c, java.util.function.Supplier<T> s) { return tx.execute(c, s::get); }

    @Test
    void wholeRunMovesTogetherWithFrozenTotalsAndMakerChecker() {
        var hr = ctx("ten_r1", "hr_payroll", "u-hr");
        var acc = ctx("ten_r1", "accountant", "u-acc");
        var adm = ctx("ten_r1", "admin", "u-adm");
        var e1 = staff.onboard(hr, emp("Synthetic One"), "e1");
        var e2 = staff.onboard(hr, emp("Synthetic Two"), "e2");
        var p1 = slip(hr, e1.id(), "2026-10", 300_000, "g1");
        var run = runs.create(hr, new RunInput("2026-10", null), "r1");
        assertThat(runs.create(hr, new RunInput("2026-10", null), "r1").run().id()).isEqualTo(run.run().id());                         // idempotent replay
        assertThat(fail(() -> runs.create(hr, new RunInput("2026-10", null), "r1b")).kind()).isEqualTo(Kind.STATE_CONFLICT);          // one run per facility and period
        var p2 = slip(hr, e2.id(), "2026-10", 200_000, "g2");                                                                            // joins the open draft run
        assertThat(p2.extras().runId()).isEqualTo(run.run().id());
        var live = runs.get(acc, run.run().id());
        assertThat(live.totals().headcount()).isEqualTo(2);
        assertThat(live.run().frozenTotals()).isNull();
        long gross = (long) staff.getPayslip(hr, p1.id()).calc().grossSalaryXaf() + (long) p2.calc().grossSalaryXaf();
        assertThat(live.totals().grossXaf()).isEqualTo(gross);
        assertThat(live.totals().netXaf()).isEqualTo((long) staff.getPayslip(hr, p1.id()).calc().netPayableXaf() + (long) p2.calc().netPayableXaf());

        // a payslip in a run is never moved on its own
        var cur1 = staff.getPayslip(hr, p1.id());
        assertThat(fail(() -> staff.submit(hr, p1.id(), cur1.version(), "s-own")).kind()).isEqualTo(Kind.STATE_CONFLICT);

        // HR cannot approve; the preparer cannot approve; submit freezes the totals and moves every payslip
        var sub = runs.submit(hr, run.run().id(), live.run().version(), "rs1");
        assertThat(sub.run().status()).isEqualTo(PayslipStatus.SUBMITTED);
        assertThat(sub.run().frozenTotals()).isEqualTo(live.totals());
        assertThat(runs.payslips(acc, run.run().id())).extracting(Payslip::status).containsOnly(PayslipStatus.SUBMITTED);
        assertThat(fail(() -> runs.approve(hr, run.run().id(), sub.run().version(), "ra0")).kind()).isEqualTo(Kind.FORBIDDEN);
        var hrAdmin = ctx("ten_r1", "admin", "u-hr");                                                                                   // same person holding admin too
        assertThat(fail(() -> runs.approve(hrAdmin, run.run().id(), sub.run().version(), "ra1")).kind()).isEqualTo(Kind.SEPARATION_OF_DUTIES);
        assertThat(fail(() -> runs.markPaid(acc, run.run().id(), sub.run().version(), "rp0")).kind()).isEqualTo(Kind.INVALID);       // not approved yet

        // reject -> everything back to draft with the reason; adjust; resubmit; approve; pay
        assertThat(fail(() -> runs.reject(acc, run.run().id(), sub.run().version(), " ", "rj0")).kind()).isEqualTo(Kind.INVALID);
        var rej = runs.reject(acc, run.run().id(), sub.run().version(), "overtime missing", "rj1");
        assertThat(rej.run().status()).isEqualTo(PayslipStatus.DRAFT);
        assertThat(rej.run().rejectionReason()).isEqualTo("overtime missing");
        assertThat(runs.payslips(hr, run.run().id())).allSatisfy(p -> { assertThat(p.status()).isEqualTo(PayslipStatus.DRAFT); assertThat(p.workflow().rejectionReason()).isEqualTo("overtime missing"); });
        var d1 = staff.getPayslip(hr, p1.id());
        runs.addAdjustment(hr, p1.id(), d1.version(), new AdjustmentInput(AdjustmentKind.EARNING, AdjustmentType.OVERTIME, 25_000L, "12 synthetic hours", null), "adj1");
        var rejNow = runs.get(hr, run.run().id());
        assertThat(rejNow.totals().grossXaf()).isEqualTo(gross + 25_000);
        var sub2 = runs.submit(hr, run.run().id(), rejNow.run().version(), "rs2");
        var appr = runs.approve(acc, run.run().id(), sub2.run().version(), "ra2");
        assertThat(appr.run().status()).isEqualTo(PayslipStatus.APPROVED);
        assertThat(appr.run().approvedByActor()).isEqualTo("u-acc");
        assertThat(runs.payslips(hr, run.run().id())).allSatisfy(p -> { assertThat(p.status()).isEqualTo(PayslipStatus.APPROVED); assertThat(p.approvedByActor()).isEqualTo("u-acc"); });
        assertThat(fail(() -> runs.markPaid(hrAdmin, run.run().id(), appr.run().version(), "rp1")).kind()).isEqualTo(Kind.SEPARATION_OF_DUTIES);
        var paid = runs.markPaid(adm, run.run().id(), appr.run().version(), "rp2");
        assertThat(runs.markPaid(adm, run.run().id(), appr.run().version(), "rp2").run().version()).isEqualTo(paid.run().version());     // replay
        assertThat(paid.run().status()).isEqualTo(PayslipStatus.PAID);
        assertThat(runs.payslips(hr, run.run().id())).allSatisfy(p -> { assertThat(p.status()).isEqualTo(PayslipStatus.PAID); assertThat(p.workflow().paidByActor()).isEqualTo("u-adm"); });
        assertThat(paid.totals()).isEqualTo(sub2.run().frozenTotals());

        String rid = run.run().id();
        assertThat(AUDIT).anyMatch(a -> a.startsWith("CREATE_PAYROLL_RUN|u-hr|" + rid)).anyMatch(a -> a.startsWith("SUBMIT_PAYROLL_RUN|u-hr|" + rid)).anyMatch(a -> a.startsWith("REJECT_PAYROLL_RUN|u-acc|" + rid))
                .anyMatch(a -> a.startsWith("APPROVE_PAYROLL_RUN|u-acc|" + rid)).anyMatch(a -> a.startsWith("PAY_PAYROLL_RUN|u-adm|" + rid))
                .anyMatch(a -> a.startsWith("ADD_PAYROLL_ADJUSTMENT|u-hr|" + p1.id()) && a.contains("12 synthetic hours"));
        assertThat(inTx(hr, () -> app.queryForObject("select count(*) from platform.outbox_events where tenant_id = 'ten_r1' and event_type like 'workforce.payroll_run.%'", Integer.class))).isGreaterThanOrEqualTo(5);
    }

    @Test
    void adjustmentsOnlyInDraftRecomputeAndAreFrozenFromSubmission() {
        var hr = ctx("ten_r2", "hr_payroll", "u-hr2");
        var acc = ctx("ten_r2", "accountant", "u-acc2");
        var e = staff.onboard(hr, emp("Synthetic Adjusted"), "e");
        var p = slip(hr, e.id(), "2026-09", 250_000, "g");
        long statutoryNet = (long) p.calc().netPayableXaf();
        assertThat(fail(() -> runs.addAdjustment(acc, p.id(), p.version(), new AdjustmentInput(AdjustmentKind.EARNING, AdjustmentType.BONUS, 1L, "x", null), "a0")).kind()).isEqualTo(Kind.FORBIDDEN);
        assertThat(fail(() -> runs.addAdjustment(hr, p.id(), p.version(), new AdjustmentInput(AdjustmentKind.DEDUCTION, AdjustmentType.BONUS, 1L, "x", null), "a1")).kind()).isEqualTo(Kind.INVALID);   // a bonus is an earning
        assertThat(fail(() -> runs.addAdjustment(hr, p.id(), p.version(), new AdjustmentInput(AdjustmentKind.EARNING, AdjustmentType.BONUS, 0L, "x", null), "a2")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> runs.addAdjustment(hr, p.id(), p.version(), new AdjustmentInput(AdjustmentKind.EARNING, AdjustmentType.BONUS, 1L, " ", null), "a3")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> runs.addAdjustment(hr, p.id(), p.version() + 7, new AdjustmentInput(AdjustmentKind.EARNING, AdjustmentType.BONUS, 1L, "x", null), "a4")).kind()).isEqualTo(Kind.VERSION_CONFLICT);
        assertThat(fail(() -> runs.addAdjustment(hr, p.id(), p.version(), new AdjustmentInput(AdjustmentKind.DEDUCTION, AdjustmentType.ADVANCE_RECOVERY, statutoryNet + 1, "too much", null), "a5")).kind()).isEqualTo(Kind.INVALID);

        var bonus = runs.addAdjustment(hr, p.id(), p.version(), new AdjustmentInput(AdjustmentKind.EARNING, AdjustmentType.BONUS, 50_000L, "synthetic performance bonus", null), "a6");
        var afterBonus = staff.getPayslip(hr, p.id());
        var expected = CameroonPayroll.calculate(PayrollFixtures.ported(), 300_000, 20_000, 15_000, 30_000);                           // the earning is taxable gross
        assertThat(afterBonus.calc().grossSalaryXaf()).isEqualTo(expected.grossSalaryXaf());
        assertThat(afterBonus.calc().irppTaxXaf()).isEqualTo(expected.irppTaxXaf());
        assertThat(afterBonus.calc().netPayableXaf()).isEqualTo(expected.netPayableXaf());
        var advance = runs.addAdjustment(hr, p.id(), afterBonus.version(), new AdjustmentInput(AdjustmentKind.DEDUCTION, AdjustmentType.ADVANCE_RECOVERY, 10_000L, "synthetic salary advance", null), "a7");
        var afterAdvance = staff.getPayslip(hr, p.id());
        assertThat(afterAdvance.calc().netPayableXaf()).isEqualTo(expected.netPayableXaf() - 10_000);
        assertThat(afterAdvance.extras().adjustmentDeductionsXaf()).isEqualTo(10_000);
        assertThat(fail(() -> runs.removeAdjustment(hr, p.id(), bonus.id(), afterAdvance.version(), " ", "rm0")).kind()).isEqualTo(Kind.INVALID);
        var removed = runs.removeAdjustment(hr, p.id(), bonus.id(), afterAdvance.version(), "entered twice", "rm1");
        assertThat(removed.active()).isFalse();
        assertThat(removed.removedByActor()).isEqualTo("u-hr2");
        var afterRemoval = staff.getPayslip(hr, p.id());
        assertThat(afterRemoval.calc().netPayableXaf()).isEqualTo(statutoryNet - 10_000);
        assertThat(runs.adjustments(acc, p.id())).hasSize(2);                                                                               // the removal is kept, not deleted

        // the database refuses an inconsistent draft recomputation and any amount change from submission on
        assertThatThrownBy(() -> tx.execute(hr, () -> app.update("update workforce.payslip set net_payable_xaf = net_payable_xaf + 1 where id = ?", p.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(hr, () -> app.update("update workforce.payslip set adjustment_deductions_xaf = 0, net_payable_xaf = net_payable_xaf + 10000 where id = ?", p.id()))).isInstanceOf(Exception.class);
        var sub = staff.submit(hr, p.id(), afterRemoval.version(), "s");                                                                 // off-cycle: individual workflow
        assertThat(fail(() -> runs.addAdjustment(hr, p.id(), sub.version(), new AdjustmentInput(AdjustmentKind.EARNING, AdjustmentType.BONUS, 1L, "late", null), "a8")).kind()).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(fail(() -> runs.removeAdjustment(hr, p.id(), advance.id(), sub.version(), "late", "rm2")).kind()).isEqualTo(Kind.STATE_CONFLICT);
        assertThatThrownBy(() -> tx.execute(hr, () -> app.update("update workforce.payroll_adjustment set removed_by_actor = 'x', removed_at = now(), removal_reason = 'sql' where id = ?", advance.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(hr, () -> app.update("insert into workforce.payroll_adjustment (tenant_id, id, payslip_id, kind, adjustment_type, amount_xaf, reason, created_by_actor, created_at) values ('ten_r2', 'sql-1', ?, 'earning', 'bonus', 5, 'sql', 'x', now())", p.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(hr, () -> app.update("update workforce.payslip set base_salary_xaf = base_salary_xaf + 1, gross_salary_xaf = gross_salary_xaf + 1 where id = ?", p.id()))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(hr, () -> app.update("delete from workforce.payroll_adjustment"))).isInstanceOf(Exception.class);

        // a paid payslip is corrected by a reversal in a later period, never in place
        var acc2 = ctx("ten_r2", "admin", "u-adm2");
        var appr = staff.approve(acc, p.id(), sub.version(), "ap");
        var paid = staff.markPaid(acc2, p.id(), appr.version(), "pp");
        var next = slip(hr, e.id(), "2026-10", 250_000, "g-next");
        var other = staff.onboard(hr, emp("Synthetic Other"), "e-other");
        var otherSlip = slip(hr, other.id(), "2026-10", 100_000, "g-other");
        assertThat(fail(() -> runs.addAdjustment(hr, next.id(), next.version(), new AdjustmentInput(AdjustmentKind.DEDUCTION, AdjustmentType.REVERSAL, 5_000L, "overpaid in September", null), "rv0")).kind()).isEqualTo(Kind.INVALID);
        assertThat(fail(() -> runs.addAdjustment(hr, next.id(), next.version(), new AdjustmentInput(AdjustmentKind.DEDUCTION, AdjustmentType.REVERSAL, 5_000L, "overpaid in September", otherSlip.id()), "rv1")).kind()).isEqualTo(Kind.INVALID);
        var rev = runs.addAdjustment(hr, next.id(), next.version(), new AdjustmentInput(AdjustmentKind.DEDUCTION, AdjustmentType.REVERSAL, 5_000L, "overpaid in September", paid.id()), "rv2");
        assertThat(rev.relatedPayslipId()).isEqualTo(paid.id());
        assertThat(fail(() -> runs.addAdjustment(hr, paid.id(), paid.version(), new AdjustmentInput(AdjustmentKind.EARNING, AdjustmentType.CORRECTION, 1L, "in place", null), "rv3")).kind()).isEqualTo(Kind.STATE_CONFLICT);
        assertThat(AUDIT).anyMatch(a -> a.startsWith("REMOVE_PAYROLL_ADJUSTMENT|u-hr2|" + p.id()) && a.contains("entered twice"));
    }

    @Test
    void databaseEnforcesRunAtomicityAndSeparationOfDuties() {
        var hr = ctx("ten_r3", "hr_payroll", "u-hr3");
        var e1 = staff.onboard(hr, emp("Synthetic A"), "e1");
        var e2 = staff.onboard(hr, emp("Synthetic B"), "e2");
        slip(hr, e1.id(), "2026-08", 150_000, "g1");
        slip(hr, e2.id(), "2026-08", 160_000, "g2");
        var run = runs.create(hr, new RunInput("2026-08", null), "r");
        var sub = runs.submit(hr, run.run().id(), run.run().version(), "s");
        String id = sub.run().id();
        // half a run approved: refused at commit
        assertThatThrownBy(() -> tx.execute(hr, () -> app.update("update workforce.payroll_run set status = 'approved', approved_by_actor = 'u-x', approved_at = now() where id = ?", id))).isInstanceOf(Exception.class);
        // one payslip of a run moved alone
        assertThatThrownBy(() -> tx.execute(hr, () -> app.update("update workforce.payslip set status = 'approved', approved_by_actor = 'u-x', approved_at = now() where run_id = ? and employee_id = ?", id, e1.id()))).isInstanceOf(Exception.class);
        // the preparer approving the run (even with the payslips moving too)
        assertThatThrownBy(() -> tx.execute(hr, () -> app.update("update workforce.payroll_run set status = 'approved', approved_by_actor = prepared_by_actor, approved_at = now() where id = ?", id))).isInstanceOf(Exception.class);
        // amounts of a submitted payslip
        assertThatThrownBy(() -> tx.execute(hr, () -> app.update("update workforce.payslip set irpp_tax_xaf = irpp_tax_xaf + 1, total_employee_deductions_xaf = total_employee_deductions_xaf + 1, net_payable_xaf = net_payable_xaf - 1 where run_id = ?", id))).isInstanceOf(Exception.class);
        // leaving a submitted run
        assertThatThrownBy(() -> tx.execute(hr, () -> app.update("update workforce.payslip set run_id = null where run_id = ?", id))).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tx.execute(hr, () -> app.update("delete from workforce.payroll_run"))).isInstanceOf(Exception.class);
        assertThat(runs.payslips(hr, id)).extracting(Payslip::status).containsOnly(PayslipStatus.SUBMITTED);
        // an approver who adjusted one of its payslips cannot approve it
        var adm = ctx("ten_r3", "admin", "u-adm3");
        var rej = runs.reject(adm, id, sub.run().version(), "recheck", "rj");
        var first = runs.payslips(hr, id).get(0);
        runs.addAdjustment(adm, first.id(), first.version(), new AdjustmentInput(AdjustmentKind.EARNING, AdjustmentType.ALLOWANCE, 1_000L, "synthetic", null), "ad");
        var sub2 = runs.submit(hr, id, runs.get(hr, id).run().version(), "s2");
        assertThat(fail(() -> runs.approve(adm, id, sub2.run().version(), "a")).kind()).isEqualTo(Kind.SEPARATION_OF_DUTIES);
        assertThat(runs.approve(ctx("ten_r3", "accountant", "u-acc3"), id, sub2.run().version(), "a2").run().status()).isEqualTo(PayslipStatus.APPROVED);
        assertThat(rej.run().rejectedByActor()).isEqualTo("u-adm3");
        assertThat(fail(() -> runs.submit(hr, runs.create(hr, new RunInput("2026-01", null), "empty").run().id(), 1, "se")).kind()).isEqualTo(Kind.INVALID);   // an empty run is not submitted
    }

    @Test
    void runsAreTenantIsolated() {
        var hr = ctx("ten_r4", "hr_payroll", "u-hr4");
        var e = staff.onboard(hr, emp("Synthetic Isolated"), "e");
        slip(hr, e.id(), "2026-07", 100_000, "g");
        var run = runs.create(hr, new RunInput("2026-07", null), "r");
        var other = ctx("ten_r5", "admin", "u-adm5");
        assertThat(fail(() -> runs.get(other, run.run().id())).kind()).isEqualTo(Kind.NOT_FOUND);
        assertThat(runs.list(other, null, null, null, 50).items()).isEmpty();
        assertThat(inTx(other, () -> app.queryForObject("select count(*) from workforce.payroll_run", Integer.class))).isZero();
        assertThat(inTx(other, () -> app.queryForObject("select count(*) from workforce.payroll_adjustment", Integer.class))).isZero();
        assertThatThrownBy(() -> tx.execute(other, () -> app.update("insert into workforce.payroll_run (tenant_id, id, run_number, period_month, status, prepared_by_actor, prepared_at) values ('ten_r4', 'x', 'RUN-X', '2026-07', 'draft', 'u', now())"))).isInstanceOf(Exception.class);
        assertThat(runs.list(hr, "2026-07", PayslipStatus.DRAFT, null, 50).items()).hasSize(1);
        assertThat(fail(() -> runs.list(ctx("ten_r4", "clinician", "u-c"), null, null, null, 50)).kind()).isEqualTo(Kind.FORBIDDEN);
    }

    private static ResultActions call(String url, String body, Long ifMatch, String key) throws Exception {
        var r = post(url).contentType(MediaType.APPLICATION_JSON).content(body == null ? "" : body);
        if (ifMatch != null) r.header("If-Match", "\"" + ifMatch + "\"");
        if (key != null) r.header("Idempotency-Key", key);
        return mvc.perform(r);
    }

    private static JsonNode json(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    @Test
    void httpChecksRoleBeforeBodyAndHeadersAndProjectsForTheAccountant() throws Exception {
        var hrc = ctx("ten_r9", "hr_payroll", "u-hr9");
        var e = staff.onboard(hrc, emp("Synthetic Http"), "e");
        var p = slip(hrc, e.id(), "2026-06", 180_000, "g");
        String base = "/api/v1/workforce/payroll-runs";
        as("ten_r9", "accountant", "u-acc9");
        call(base, "{not json", null, null).andExpect(status().isForbidden());                                                          // role before body and headers
        call("/api/v1/workforce/payslips/" + p.id() + "/adjustments", "{not json", null, null).andExpect(status().isForbidden());
        call("/api/v1/workforce/payslips/" + p.id() + "/adjustments/x/removal", "{not json", null, null).andExpect(status().isForbidden());
        as("ten_r9", "hr_payroll", "u-hr9");
        call(base + "/any/approval", null, null, null).andExpect(status().isForbidden());
        call(base + "/any/rejection", "{not json", null, null).andExpect(status().isForbidden());
        call(base + "/any/payment", null, null, null).andExpect(status().isForbidden());
        call(base, "{\"periodMonth\":\"2026-06\"}", null, null).andExpect(status().isBadRequest());                                      // Idempotency-Key required
        call(base, "{not json", null, "h0").andExpect(status().isBadRequest());
        JsonNode run = json(call(base, "{\"periodMonth\":\"2026-06\"}", null, "h1").andExpect(status().isCreated()));
        assertThat(run.get("totals").get("headcount").asInt()).isEqualTo(1);
        assertThat(run.get("totalsFrozen").asBoolean()).isFalse();
        String rid = run.get("id").asString();
        JsonNode slipNow = json(mvc.perform(get("/api/v1/workforce/payslips/" + p.id())).andExpect(status().isOk()));
        assertThat(slipNow.get("payrollRunId").asString()).isEqualTo(rid);
        call("/api/v1/workforce/payslips/" + p.id() + "/adjustments", "{\"kind\":\"earning\",\"type\":\"bonus\",\"amountXaf\":5000,\"reason\":\"synthetic\"}", null, "h2").andExpect(status().isBadRequest());   // If-Match required
        call("/api/v1/workforce/payslips/" + p.id() + "/adjustments", "{\"kind\":\"earning\",\"type\":\"wizardry\",\"amountXaf\":5000,\"reason\":\"synthetic\"}", slipNow.get("version").asLong(), "h3").andExpect(status().isBadRequest());
        JsonNode adj = json(call("/api/v1/workforce/payslips/" + p.id() + "/adjustments", "{\"kind\":\"earning\",\"type\":\"bonus\",\"amountXaf\":5000,\"reason\":\"synthetic\"}", slipNow.get("version").asLong(), "h4").andExpect(status().isCreated()));
        assertThat(adj.get("active").asBoolean()).isTrue();
        assertThat(json(mvc.perform(get("/api/v1/workforce/payslips/" + p.id() + "/adjustments")).andExpect(status().isOk())).get("items")).hasSize(1);
        JsonNode r1 = json(mvc.perform(get(base + "/" + rid)).andExpect(status().isOk()));
        call(base + "/" + rid + "/submission", null, null, "h5").andExpect(status().isBadRequest());                                      // If-Match required
        JsonNode sub = json(call(base + "/" + rid + "/submission", null, r1.get("version").asLong(), "h6").andExpect(status().isOk()));
        assertThat(sub.get("status").asString()).isEqualTo("submitted");
        assertThat(sub.get("totalsFrozen").asBoolean()).isTrue();
        JsonNode slipSub = json(mvc.perform(get("/api/v1/workforce/payslips/" + p.id())).andExpect(status().isOk()));
        call("/api/v1/workforce/payslips/" + p.id() + "/adjustments", "{\"kind\":\"earning\",\"type\":\"bonus\",\"amountXaf\":5000,\"reason\":\"late\"}", slipSub.get("version").asLong(), "h7").andExpect(status().isConflict());
        as("ten_r9", "accountant", "u-acc9");
        call("/api/v1/workforce/payslips/" + p.id() + "/approval", null, slipSub.get("version").asLong(), "h8").andExpect(status().isConflict());   // in a run: approve the run
        call(base + "/" + rid + "/rejection", "{}", sub.get("version").asLong(), "h9").andExpect(status().isBadRequest());                 // reason required
        JsonNode slips = json(mvc.perform(get(base + "/" + rid + "/payslips")).andExpect(status().isOk()));
        assertThat(slips.get("items").get(0).get("cnpsMatricule").isNull()).isTrue();                                                   // minimum necessary
        assertThat(slips.get("items").get(0).get("redacted").asBoolean()).isTrue();
        JsonNode appr = json(call(base + "/" + rid + "/approval", null, sub.get("version").asLong(), "h10").andExpect(status().isOk()));
        assertThat(appr.get("status").asString()).isEqualTo("approved");
        assertThat(appr.get("totals").get("grossXaf").asLong()).isEqualTo(sub.get("totals").get("grossXaf").asLong());
        assertThat(json(mvc.perform(get(base).param("status", "approved")).andExpect(status().isOk())).get("items")).hasSize(1);
        mvc.perform(get(base).param("status", "bogus")).andExpect(status().isBadRequest());
        as("ten_r9", "clinician", "u-c");
        mvc.perform(get(base)).andExpect(status().isForbidden());
        as("ten_r1", "admin", "u-x");
        mvc.perform(get(base)).andExpect(status().isNotFound());                                                                           // flag off
    }
}
