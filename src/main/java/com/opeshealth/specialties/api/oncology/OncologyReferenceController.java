package com.opeshealth.specialties.api.oncology;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.application.SpecialtiesException;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.oncology.OncologyModule;
import com.opeshealth.specialties.application.oncology.OncologyReferenceRepository.*;
import com.opeshealth.specialties.application.oncology.OncologyReferenceService;
import com.opeshealth.specialties.domain.oncology.OncologyReference.Term;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Module 28 oncology reference data and records: TNM stage grouping, CTCAE grading, ICD-O format check, all over clinic-imported tables. Flag {@code api.oncology} (default OFF => 404, the
 * module's existing flag). The role is checked in the service BEFORE any body or query value is parsed.
 */
@RestController
@RequestMapping("/api/v1/specialties/oncology")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class OncologyReferenceController {
    public record TnmImportBody(String siteCode, String stagingSystem, String edition, String source, List<OncologyReferenceService.RuleIn> rules) {}
    public record CtcaeImportBody(String edition, String source, List<OncologyReferenceService.TermIn> terms) {}
    public record StagingBody(String facilityId, String patientId, String tnmReferenceId, String basis, String t, String n, String m, String stagedOn, String icdoTopography, String icdoMorphology, String note) {}
    public record AdverseEventBody(String facilityId, String patientId, String catalogueId, String termCode, Integer grade, String onsetDate, String note) {}

    public record ReferenceView(String id, String kind, String siteCode, String stagingSystem, String edition, String source, int rowCount, boolean active, String importedBy, String importedAt) {}
    public record ReferenceList(List<ReferenceView> items) {}
    public record TermView(String code, String name, String soc, List<Integer> grades) {}
    public record TermPage(List<TermView> items, String nextCursor) {}
    public record StagingView(String id, String facilityId, String patientId, String tnmReferenceId, String stagingSystem, String edition, String siteCode, String basis, String t, String n, String m,
                              String stageGroup, String icdoTopography, String icdoMorphology, String stagedOn, String note, String recordedBy, String createdAt) {}
    public record StagingPage(List<StagingView> items, String nextCursor) {}
    public record AdverseEventView(String id, String facilityId, String patientId, String catalogueId, String edition, String termCode, String termName, int grade, String onsetDate, String note, String recordedBy, String createdAt) {}
    public record AdverseEventPage(List<AdverseEventView> items, String nextCursor) {}
    public record IcdoCheck(boolean valid, String reason) {}
    public record IcdoView(boolean valid, IcdoCheck topography, IcdoCheck morphology) {}

    private final OncologyReferenceService service;
    private final TenantFeatureFlags flags;

    public OncologyReferenceController(OncologyReferenceService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, OncologyModule.SPEC.flag())) throw new SpecialtiesException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static LocalDate date(String v, String what) {
        if (v == null || v.isBlank()) return null;
        try { return LocalDate.parse(v); } catch (DateTimeParseException e) { throw new SpecialtiesException(Kind.INVALID, what + " must be a date (YYYY-MM-DD)"); }
    }

    static ReferenceView view(RefSet s) {
        return new ReferenceView(s.id(), s.kind(), s.siteCode(), s.stagingSystem(), s.edition(), s.source(), s.rowCount(), s.active(), s.importedBy(), s.importedAt().toString());
    }

    static StagingView view(Staging s) {
        return new StagingView(s.id(), s.facilityId(), s.patientId(), s.referenceSetId(), s.stagingSystem(), s.edition(), s.siteCode(), s.basis(), s.t(), s.n(), s.m(), s.stageGroup(), s.icdoTopography(),
                s.icdoMorphology(), s.stagedOn().toString(), s.note(), s.recordedBy(), s.createdAt().toString());
    }

    static AdverseEventView view(AdverseEvent e) {
        return new AdverseEventView(e.id(), e.facilityId(), e.patientId(), e.referenceSetId(), e.edition(), e.termCode(), e.termName(), e.grade(), e.onsetDate().toString(), e.note(), e.recordedBy(), e.createdAt().toString());
    }

    @PostMapping("/tnm-references")
    @ResponseStatus(HttpStatus.CREATED)
    public ReferenceView importTnm(@RequestBody(required = false) TnmImportBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        return view(service.importTnm(ctx, in == null ? null : new OncologyReferenceService.TnmImport(in.siteCode(), in.stagingSystem(), in.edition(), in.source(), in.rules()), key));
    }

    @GetMapping("/tnm-references")
    public ReferenceList listTnm() { return new ReferenceList(service.list(gate(), "tnm_grouping").stream().map(OncologyReferenceController::view).toList()); }

    @PostMapping("/ctcae-catalogues")
    @ResponseStatus(HttpStatus.CREATED)
    public ReferenceView importCtcae(@RequestBody(required = false) CtcaeImportBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        return view(service.importCtcae(ctx, in == null ? null : new OncologyReferenceService.CtcaeImport(in.edition(), in.source(), in.terms()), key));
    }

    @GetMapping("/ctcae-catalogues")
    public ReferenceList listCtcae() { return new ReferenceList(service.list(gate(), "ctcae_catalogue").stream().map(OncologyReferenceController::view).toList()); }

    @GetMapping("/ctcae-catalogues/{id}/terms")
    public TermPage terms(@PathVariable String id, @RequestParam(required = false) String q, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.terms(gate(), id, q, cursor, limit);
        return new TermPage(page.items().stream().map((Term t) -> new TermView(t.code(), t.name(), t.soc(), t.grades())).toList(), page.nextCursor());
    }

    @GetMapping("/icdo-validation")
    public IcdoView icdo(@RequestParam(required = false) String topography, @RequestParam(required = false) String morphology) {
        var r = service.validateIcdo(gate(), topography, morphology);
        return new IcdoView(r.valid(), new IcdoCheck(r.topography().valid(), r.topography().reason()), new IcdoCheck(r.morphology().valid(), r.morphology().reason()));
    }

    @PostMapping("/staging-records")
    @ResponseStatus(HttpStatus.CREATED)
    public StagingView stage(@RequestBody(required = false) StagingBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeWrite(ctx);
        return view(service.stage(ctx, in == null ? null : new OncologyReferenceService.StagingInput(in.facilityId(), in.patientId(), in.tnmReferenceId(), in.basis(), in.t(), in.n(), in.m(),
                date(in.stagedOn(), "stagedOn"), in.icdoTopography(), in.icdoMorphology(), in.note()), key));
    }

    @GetMapping("/staging-records")
    public StagingPage listStaging(@RequestParam(required = false) String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.listStaging(gate(), patientId, cursor, limit);
        return new StagingPage(page.items().stream().map(OncologyReferenceController::view).toList(), page.nextCursor());
    }

    @GetMapping("/staging-records/{id}")
    public StagingView getStaging(@PathVariable String id) { return view(service.getStaging(gate(), id)); }

    @PostMapping("/adverse-events")
    @ResponseStatus(HttpStatus.CREATED)
    public AdverseEventView recordAdverseEvent(@RequestBody(required = false) AdverseEventBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeWrite(ctx);
        return view(service.recordAdverseEvent(ctx, in == null ? null : new OncologyReferenceService.AdverseEventInput(in.facilityId(), in.patientId(), in.catalogueId(), in.termCode(), in.grade(),
                date(in.onsetDate(), "onsetDate"), in.note()), key));
    }

    @GetMapping("/adverse-events")
    public AdverseEventPage listAdverseEvents(@RequestParam(required = false) String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.listAdverseEvents(gate(), patientId, cursor, limit);
        return new AdverseEventPage(page.items().stream().map(OncologyReferenceController::view).toList(), page.nextCursor());
    }

    @GetMapping("/adverse-events/{id}")
    public AdverseEventView getAdverseEvent(@PathVariable String id) { return view(service.getAdverseEvent(gate(), id)); }
}
