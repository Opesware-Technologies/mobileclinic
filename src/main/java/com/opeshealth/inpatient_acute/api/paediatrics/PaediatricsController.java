package com.opeshealth.inpatient_acute.api.paediatrics;

import com.opeshealth.inpatient_acute.application.InpatientException;
import com.opeshealth.inpatient_acute.application.InpatientException.Kind;
import com.opeshealth.inpatient_acute.application.paediatrics.PaediatricReferenceRepository.RefSet;
import com.opeshealth.inpatient_acute.application.paediatrics.PaediatricsService;
import com.opeshealth.inpatient_acute.domain.paediatrics.EpiSchedule;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Module 24 paediatrics: growth z-scores (LMS) and immunisation due/overdue over clinic-imported reference tables. Flag {@code api.neonatal} (default OFF => 404, the module's existing flag).
 * The role is checked in the service BEFORE any body value is parsed.
 */
@RestController
@RequestMapping("/api/v1/inpatient-acute/paediatrics")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PaediatricsController {
    public static final String FLAG = "api.neonatal";

    public record GrowthImportBody(String indicator, String sex, String ageUnit, Boolean tailAdjustment, String source, String version, List<PaediatricsService.GrowthRow> rows) {}
    public record ScheduleImportBody(String source, String version, List<PaediatricsService.DoseIn> doses) {}
    public record ZScoreBody(String indicator, String sex, String dateOfBirth, String measuredOn, Double value) {}
    public record GivenBody(String vaccineCode, Integer doseNumber, String givenOn) {}
    public record AssessBody(String dateOfBirth, String asOf, List<GivenBody> given) {}

    public record ReferenceSetView(String id, String kind, String indicator, String sex, String ageUnit, boolean tailAdjustment, String source, String version, int rowCount, boolean active, String importedBy, String importedAt) {}
    public record ReferenceSetList(List<ReferenceSetView> items) {}
    public record ZScoreView(String indicator, String sex, long ageDays, double age, String ageUnit, double zScore, boolean interpolated, boolean tailAdjusted, String referenceSetId, String source, String version) {}
    public record DoseStatusView(String vaccineCode, int doseNumber, String label, String status, String dueOn, String overdueFrom, String givenOn) {}
    public record AssessmentView(String scheduleId, String source, String version, long ageDays, List<DoseStatusView> doses) {}

    private final PaediatricsService service;
    private final TenantFeatureFlags flags;

    public PaediatricsController(PaediatricsService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new InpatientException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static LocalDate date(String v, String what) {
        if (v == null || v.isBlank()) return null;
        try { return LocalDate.parse(v); } catch (DateTimeParseException e) { throw new InpatientException(Kind.INVALID, what + " must be a date (YYYY-MM-DD)"); }
    }

    static ReferenceSetView view(RefSet s) {
        return new ReferenceSetView(s.id(), s.kind(), s.indicator(), s.sex(), s.ageUnit(), s.tailAdjustment(), s.source(), s.versionLabel(), s.rowCount(), s.active(), s.importedBy(), s.importedAt().toString());
    }

    @PostMapping("/growth-references")
    @ResponseStatus(HttpStatus.CREATED)
    public ReferenceSetView importGrowth(@RequestBody(required = false) GrowthImportBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        return view(service.importGrowth(ctx, in == null ? null : new PaediatricsService.GrowthImport(in.indicator(), in.sex(), in.ageUnit(), in.tailAdjustment(), in.source(), in.version(), in.rows()), key));
    }

    @GetMapping("/growth-references")
    public ReferenceSetList listGrowth() {
        return new ReferenceSetList(service.list(gate(), "growth_lms").stream().map(PaediatricsController::view).toList());
    }

    @PostMapping("/growth-zscores")
    public ZScoreView zScore(@RequestBody(required = false) ZScoreBody in) {
        TenantContext ctx = gate();
        service.authorizeCalc(ctx);
        var r = service.zScore(ctx, in == null ? null : new PaediatricsService.ZInput(in.indicator(), in.sex(), date(in.dateOfBirth(), "dateOfBirth"), date(in.measuredOn(), "measuredOn"), in.value()));
        return new ZScoreView(r.indicator(), r.sex(), r.ageDays(), r.age(), r.ageUnit(), r.zScore(), r.interpolated(), r.tailAdjusted(), r.referenceSetId(), r.source(), r.versionLabel());
    }

    @PostMapping("/immunisation-schedules")
    @ResponseStatus(HttpStatus.CREATED)
    public ReferenceSetView importSchedule(@RequestBody(required = false) ScheduleImportBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        return view(service.importSchedule(ctx, in == null ? null : new PaediatricsService.ScheduleImport(in.source(), in.version(), in.doses()), key));
    }

    @GetMapping("/immunisation-schedules")
    public ReferenceSetList listSchedules() {
        return new ReferenceSetList(service.list(gate(), "epi_schedule").stream().map(PaediatricsController::view).toList());
    }

    @PostMapping("/immunisation-assessments")
    public AssessmentView assess(@RequestBody(required = false) AssessBody in) {
        TenantContext ctx = gate();
        service.authorizeCalc(ctx);
        PaediatricsService.AssessInput input = null;
        if (in != null) {
            List<PaediatricsService.GivenIn> given = in.given() == null ? null : in.given().stream().map(g -> g == null ? null : new PaediatricsService.GivenIn(g.vaccineCode(), g.doseNumber(), date(g.givenOn(), "givenOn"))).toList();
            input = new PaediatricsService.AssessInput(date(in.dateOfBirth(), "dateOfBirth"), date(in.asOf(), "asOf"), given);
        }
        var r = service.assess(ctx, input);
        return new AssessmentView(r.scheduleId(), r.source(), r.versionLabel(), r.ageDays(), r.doses().stream().map(PaediatricsController::dose).toList());
    }

    private static DoseStatusView dose(EpiSchedule.Result r) {
        return new DoseStatusView(r.dose().vaccineCode(), r.dose().doseNumber(), r.dose().label(), r.status().name().toLowerCase(java.util.Locale.ROOT), r.dueOn().toString(),
                r.overdueFrom() == null ? null : r.overdueFrom().toString(), r.givenOn() == null ? null : r.givenOn().toString());
    }
}
