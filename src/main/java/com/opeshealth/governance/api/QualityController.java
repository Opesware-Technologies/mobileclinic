package com.opeshealth.governance.api;

import com.opeshealth.governance.application.quality.QualityService;
import com.opeshealth.governance.domain.quality.Quality.*;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.function.Function;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Module 76 Incident, Risk and Quality (G3, D1421-D1429). Gated by property opes.api.v1.enabled and the per-tenant flag api.quality_incidents (default OFF => 404). The role is checked in the
 * service BEFORE any body or path value is parsed: a refused role gets 403, never 400.
 */
@RestController
@RequestMapping("/api/v1/governance")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class QualityController {
    public static final String FLAG = "api.quality_incidents";

    public record ReportBody(String facilityId, String type, Boolean anonymous, String patientId, String occurredAt, String location, String description) {}
    public record LevelBody(String labelEn, String labelFr, Integer rank, Boolean requiresRca, Boolean active) {}
    public record TriageBody(String severityCode) {}
    public record CloseBody(String closureSummary) {}
    public record LessonsBody(String lessons) {}
    public record RcaBody(String method, String findings, String rootCauses) {}
    public record CapaBody(String kind, String description, String ownerId, String dueDate) {}
    public record CapaUpdateBody(String status, String completionNote) {}

    public record LevelView(String code, String labelEn, String labelFr, int rank, boolean requiresRca, boolean active, String updatedBy, String updatedAt, long version) {}
    public record LevelList(List<LevelView> items) {}
    public record IncidentView(String id, String facilityId, String type, boolean anonymous, String reportedBy, String patientId, String occurredAt, String location, String description, String status,
                               String severityCode, Long severityVersion, String triagedBy, String triagedAt, String closedBy, String closedAt, String closureSummary, String lessons,
                               String lessonsSharedBy, String lessonsSharedAt, String createdAt, String updatedAt, long version) {}
    public record IncidentPage(List<IncidentView> items, String nextCursor) {}
    public record RcaView(String incidentId, String method, String findings, String rootCauses, String completedBy, String completedAt, String updatedAt) {}
    public record CapaView(String id, String incidentId, String kind, String description, String ownerId, String dueDate, String status, String completionNote, String completedAt, String createdBy,
                           String createdAt, String updatedAt, long version) {}
    public record CapaList(List<CapaView> items) {}

    private final QualityService service;
    private final TenantFeatureFlags flags;

    public QualityController(QualityService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static <E> E parse(String v, Function<String, E> f, String what) {
        if (v == null) return null;
        try { return f.apply(v); } catch (IllegalArgumentException | DateTimeParseException e) { throw new Failure(Kind.INVALID, "invalid " + what); }
    }

    private static String s(Object o) { return o == null ? null : o.toString(); }

    static LevelView view(SeverityLevel l) { return new LevelView(l.code(), l.labelEn(), l.labelFr(), l.rank(), l.requiresRca(), l.active(), l.updatedBy(), s(l.updatedAt()), l.version()); }

    static IncidentView view(Incident i) {
        return new IncidentView(i.id(), i.facilityId(), i.type().db(), i.anonymous(), i.reportedBy(), i.patientId(), s(i.occurredAt()), i.location(), i.description(), i.status().db(), i.severityCode(),
                i.severityVersion(), i.triagedBy(), s(i.triagedAt()), i.closedBy(), s(i.closedAt()), i.closureSummary(), i.lessons(), i.lessonsSharedBy(), s(i.lessonsSharedAt()), s(i.createdAt()), s(i.updatedAt()), i.version());
    }

    static CapaView view(Capa c) {
        return new CapaView(c.id(), c.incidentId(), c.kind().db(), c.description(), c.ownerId(), s(c.dueDate()), c.status().db(), c.completionNote(), s(c.completedAt()), c.createdBy(), s(c.createdAt()), s(c.updatedAt()), c.version());
    }

    // ---- configuration ------------------------------------------------------------------------------------------------------------
    @GetMapping("/quality-severity-levels")
    public LevelList levels() { return new LevelList(service.levels(gate()).stream().map(QualityController::view).toList()); }

    @PutMapping("/quality-severity-levels/{code}")
    public LevelView putLevel(@PathVariable String code, @RequestHeader(value = "If-Match", required = false) Long ifMatch, @RequestBody(required = false) LevelBody in) {
        TenantContext ctx = gate();
        return view(service.putLevel(ctx, code, ifMatch, in == null ? null : new QualityService.LevelInput(in.labelEn(), in.labelFr(), in.rank(), in.requiresRca(), in.active())));
    }

    // ---- incidents ----------------------------------------------------------------------------------------------------------------
    @PostMapping("/quality-incidents")
    @ResponseStatus(HttpStatus.CREATED)
    public IncidentView report(@RequestBody(required = false) ReportBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeReport(ctx);
        QualityService.ReportInput ri = in == null ? null : new QualityService.ReportInput(in.facilityId(), parse(in.type(), Type::fromDb, "type"), Boolean.TRUE.equals(in.anonymous()), in.patientId(),
                parse(in.occurredAt(), Instant::parse, "occurredAt"), in.location(), in.description());
        return view(service.report(ctx, ri, key));
    }

    @GetMapping("/quality-incidents")
    public IncidentPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String type, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        var p = service.list(ctx, parse(status, Status::fromDb, "status"), parse(type, Type::fromDb, "type"), cursor, limit);
        return new IncidentPage(p.items().stream().map(QualityController::view).toList(), p.nextCursor());
    }

    @GetMapping("/quality-incidents/{id}")
    public IncidentView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/quality-incidents/{id}/triage")
    public IncidentView triage(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) TriageBody in) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        return view(service.triage(ctx, id, ifMatch, in == null ? null : in.severityCode()));
    }

    @PostMapping("/quality-incidents/{id}/investigation")
    public IncidentView investigate(@PathVariable String id, @RequestHeader("If-Match") long ifMatch) { return view(service.startInvestigation(gate(), id, ifMatch)); }

    @PutMapping("/quality-incidents/{id}/rca")
    public RcaView saveRca(@PathVariable String id, @RequestBody(required = false) RcaBody in) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        return view(service.saveRca(ctx, id, in == null ? null : new QualityService.RcaInput(in.method(), in.findings(), in.rootCauses())));
    }

    @GetMapping("/quality-incidents/{id}/rca")
    public RcaView rca(@PathVariable String id) { return view(service.rca(gate(), id)); }

    @PostMapping("/quality-incidents/{id}/capas")
    @ResponseStatus(HttpStatus.CREATED)
    public CapaView addCapa(@PathVariable String id, @RequestBody(required = false) CapaBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        return view(service.addCapa(ctx, id, in == null ? null : new QualityService.CapaInput(parse(in.kind(), CapaKind::fromDb, "kind"), in.description(), in.ownerId(), parse(in.dueDate(), LocalDate::parse, "dueDate")), key));
    }

    @GetMapping("/quality-incidents/{id}/capas")
    public CapaList capas(@PathVariable String id) { return new CapaList(service.capas(gate(), id).stream().map(QualityController::view).toList()); }

    @PostMapping("/quality-capas/{capaId}/status")
    public CapaView updateCapa(@PathVariable String capaId, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) CapaUpdateBody in) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        return view(service.updateCapa(ctx, capaId, ifMatch, in == null ? null : new QualityService.CapaUpdate(parse(in.status(), CapaStatus::fromDb, "status"), in.completionNote())));
    }

    @PostMapping("/quality-incidents/{id}/closure")
    public IncidentView close(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) CloseBody in) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        return view(service.close(ctx, id, ifMatch, in == null ? null : in.closureSummary()));
    }

    @PostMapping("/quality-incidents/{id}/lessons")
    public IncidentView lessons(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) LessonsBody in) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        return view(service.shareLessons(ctx, id, ifMatch, in == null ? null : in.lessons()));
    }

    static RcaView view(Rca r) { return new RcaView(r.incidentId(), r.method(), r.findings(), r.rootCauses(), r.completedBy(), s(r.completedAt()), s(r.updatedAt())); }
}
