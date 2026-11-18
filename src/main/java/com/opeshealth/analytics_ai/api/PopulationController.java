package com.opeshealth.analytics_ai.api;

import com.opeshealth.analytics_ai.application.PopulationReadModelService;
import com.opeshealth.analytics_ai.domain.Population.*;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/**
 * Module 82 population health read model (verification required: CMS cell size suppression policy; HIPAA 45 CFR 164.514(b)). Flag api.analytics_bi (default OFF => 404). Read-only. The role is checked
 * before any parameter is parsed.
 */
@RestController
@RequestMapping("/api/v1/population-health")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PopulationController {
    public static final String FLAG = "api.analytics_bi";

    public record CellView(String facilityId, String gender, int bandStartYears, int bandWidthYears, Integer count, boolean suppressed) {}
    public record RegistrationsView(int bandWidthYears, int minCellSize, List<CellView> cells) {}

    private final PopulationReadModelService service;
    private final TenantFeatureFlags flags;

    public PopulationController(PopulationReadModelService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static Instant instant(String v, String what) {
        if (v == null) return null;
        try { return Instant.parse(v); } catch (DateTimeParseException e) { throw new Failure(Kind.INVALID, "invalid " + what); }
    }

    private static Integer integer(String v, String what) {
        if (v == null) return null;
        try { return Integer.valueOf(v.trim()); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "invalid " + what); }
    }

    @GetMapping("/registrations")
    public RegistrationsView registrations(@RequestParam(required = false) String from, @RequestParam(required = false) String to, @RequestParam(required = false) String bandWidthYears,
                                           @RequestParam(required = false) String minCellSize) {
        TenantContext ctx = gate();
        service.authorize(ctx);   // the role is refused before any query value is parsed (a refused role never sees 400)
        Registrations r = service.registrations(ctx, instant(from, "from"), instant(to, "to"), integer(bandWidthYears, "bandWidthYears"), integer(minCellSize, "minCellSize"));
        return new RegistrationsView(r.bandWidthYears(), r.minCellSize(), r.cells().stream().map(c -> new CellView(c.facilityId(), c.gender(), c.bandStartYears(), c.bandWidthYears(), c.count(), c.suppressed())).toList());
    }

    public record ClusterView(String region, String healthDistrict, String village, Integer patientCount, boolean suppressed) {}
    public record CoverageView(int minCellSize, List<ClusterView> clusters) {}
    public record ReportingConfigView(Integer minCellSize, long version) {}
    public record ReportingConfigRequest(Integer minCellSize, String reason) {}

    /** TS getCoverageClusters: counts per region / health district / village, suppressed below the clinic's configured minimum cell size (unset => owner default 5). */
    @GetMapping("/coverage-clusters")
    public CoverageView coverage(@RequestParam(required = false) String from, @RequestParam(required = false) String to) {
        TenantContext ctx = gate();
        service.authorize(ctx);
        Coverage c = service.coverage(ctx, instant(from, "from"), instant(to, "to"));
        return new CoverageView(c.minCellSize(), c.clusters().stream().map(x -> new ClusterView(x.region(), x.healthDistrict(), x.village(), x.patientCount(), x.suppressed())).toList());
    }

    @GetMapping("/reporting-config")
    public ReportingConfigView config() {
        ReportingConfig c = service.config(gate());
        return new ReportingConfigView(c.minCellSize(), c.version());
    }

    @PutMapping("/reporting-config")
    public ReportingConfigView setConfig(@RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) ReportingConfigRequest body) {
        TenantContext ctx = gate();
        service.authorize(ctx);   // role before header or body
        Long v = ifMatch == null ? null : integerLong(ifMatch.replace("\"", ""));
        ReportingConfig c = service.setConfig(ctx, v, body == null ? null : body.minCellSize(), body == null ? null : body.reason());
        return new ReportingConfigView(c.minCellSize(), c.version());
    }

    private static Long integerLong(String v) {
        try { return Long.valueOf(v.trim()); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "invalid If-Match"); }
    }
}
