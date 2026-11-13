package com.opeshealth.patient_access.api;

import com.opeshealth.patient_access.api.PatientAccessDtos.*;
import com.opeshealth.patient_access.application.PatientRepository.AgeBracket;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Typed patient API. Gated by property opes.api.v1.enabled and the per-tenant flag api.patient_access (default OFF). */
@RestController
@RequestMapping("/api/v1/patient-access/patients")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PatientsController extends PatientAccessApi {
    private final PatientService service;

    public PatientsController(PatientService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public PatientPage list(@RequestParam(required = false) String q, @RequestParam(required = false) String ageBracket,
                            @RequestParam(defaultValue = "false") boolean includeArchived, @RequestParam(required = false) String cursor,
                            @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        AgeBracket b = ageBracket == null ? AgeBracket.ALL : AgeBracket.valueOf(ageBracket.toUpperCase());
        var page = service.list(ctx, q, b, includeArchived, cursor, bounded(limit));
        return new PatientPage(page.items().stream().map(PatientAccessDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public PatientView get(@PathVariable String id) {
        return PatientAccessDtos.view(service.get(gate(), id));
    }

    @PostMapping
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public PatientView register(@RequestBody PatientInput in, @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        var ctx = gate();
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new com.opeshealth.patient_access.application.PatientAccessException(
                    com.opeshealth.patient_access.application.PatientAccessException.Kind.INVALID, "Idempotency-Key header is required");
        }
        return PatientAccessDtos.view(service.register(ctx, in.facilityId(), PatientAccessDtos.toDraft(in), idempotencyKey));
    }

    @PutMapping("/{id}")
    public PatientView update(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody PatientInput in) {
        return PatientAccessDtos.view(service.update(gate(), id, ifMatch, PatientAccessDtos.toDraft(in)));
    }

    /** Replaces the legacy hard delete: the record stays, with actor, time and reason. */
    @PostMapping("/{id}/archive")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void archive(@PathVariable String id, @RequestBody ArchiveRequest in) {
        service.archive(gate(), id, in.reason());
    }

    /** Admin only. */
    @PutMapping("/{id}/clinic-number")
    public PatientView changeClinicNumber(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody ClinicNumberRequest in) {
        return PatientAccessDtos.view(service.changeClinicNumber(gate(), id, ifMatch, in.clinicNumber(), in.reason()));
    }

    @GetMapping("/numbering")
    public NumberingView numbering(@RequestParam(required = false) String facilityId) {
        var n = service.getNumbering(gate(), facilityId);
        return new NumberingView(n.prefix(), n.start());
    }

    /** Admin only. */
    @PutMapping("/numbering")
    public NumberingView updateNumbering(@RequestBody NumberingRequest in) {
        var n = service.updateNumbering(gate(), in.facilityId(), in.prefix(), in.start());
        return new NumberingView(n.prefix(), n.start());
    }
}
