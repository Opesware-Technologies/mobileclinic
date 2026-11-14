package com.opeshealth.governance.api;

import com.opeshealth.governance.api.GovernanceDtos.*;
import com.opeshealth.governance.application.FormService;
import com.opeshealth.governance.domain.Forms;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/governance/forms")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class FormsController extends GovernanceApi {
    private final FormService service;

    public FormsController(FormService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    private static FormService.FormInput input(FormRequest in) {
        List<Forms.Field> fields;
        try {
            fields = in.fields() == null ? List.of() : in.fields().stream().map(f -> new Forms.Field(f.id(), f.key(), f.labelEn(), f.labelFr(), parse(f.type(), Forms.FieldType::fromDb, "field type"), Boolean.TRUE.equals(f.required()), f.options(),
                    f.terminologyBinding(), f.conditionalOnFieldKey(), f.conditionalEqualsValue())).toList();
        } catch (Forms.FormValidationException e) {
            throw new com.opeshealth.governance.application.GovernanceException(com.opeshealth.governance.application.GovernanceException.Kind.INVALID, e.getMessage());
        }
        return new FormService.FormInput(in.formCode(), in.blueprintSection(), in.moduleNumber(), in.titleEn(), in.titleFr(), fields, in.changelogNote());
    }

    @GetMapping
    public FormPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        var page = service.list(ctx, parse(status, Forms.Status::fromDb, "status"), cursor, bounded(limit));
        return new FormPage(page.items().stream().map(t -> GovernanceDtos.view(service.get(ctx, t.id()))).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public FormView get(@PathVariable String id) { return GovernanceDtos.view(service.get(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FormView create(@RequestBody FormRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return GovernanceDtos.view(service.create(ctx, input(in), key));
    }

    /** Releases the next version; earlier versions and the submissions locked to them are untouched. */
    @PostMapping("/{id}/versions")
    @ResponseStatus(HttpStatus.CREATED)
    public FormView revise(@PathVariable String id, @RequestBody FormRequest in) { return GovernanceDtos.view(service.revise(gate(), id, input(in))); }

    @GetMapping("/{id}/versions")
    public VersionList versions(@PathVariable String id, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        int after;
        try {
            after = cursor == null || cursor.isBlank() ? 0 : Integer.parseInt(cursor);
        } catch (NumberFormatException e) {
            throw new com.opeshealth.governance.application.GovernanceException(com.opeshealth.governance.application.GovernanceException.Kind.INVALID, "invalid cursor");
        }
        int n = bounded(limit);
        var rest = service.versions(gate(), id).stream().filter(v -> v.version() > after).limit(n + 1L).toList();
        var shown = rest.size() > n ? rest.subList(0, n) : rest;
        return new VersionList(shown.stream().map(GovernanceDtos::view).toList(), rest.size() > n ? String.valueOf(shown.get(shown.size() - 1).version()) : null);
    }

    @PostMapping("/{id}/submissions")
    @ResponseStatus(HttpStatus.CREATED)
    public SubmissionView submit(@PathVariable String id, @RequestBody SubmissionRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return GovernanceDtos.view(service.submit(ctx, id, in.patientId(), in.values(), key));
    }

    @GetMapping("/{id}/submissions")
    public SubmissionPage submissions(@PathVariable String id, @RequestParam(required = false) String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.submissions(gate(), id, patientId, cursor, bounded(limit));
        return new SubmissionPage(page.items().stream().map(GovernanceDtos::view).toList(), page.nextCursor());
    }
}
