package com.opeshealth.inpatient_acute.api;

import com.opeshealth.inpatient_acute.api.InpatientDtos.*;
import com.opeshealth.inpatient_acute.application.InpatientService;
import com.opeshealth.inpatient_acute.domain.Inpatient.AdmissionStatus;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.http.HttpStatus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api/v1/inpatient-acute/admissions")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class AdmissionsController extends InpatientApi {
    private final InpatientService service;
    private final JsonMapper mapper = JsonMapper.builder().build();

    public AdmissionsController(InpatientService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public AdmissionPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor,
                              @RequestParam(defaultValue = "50") int limit) {
        var page = service.admissions(gate(), patientId, parse(status, AdmissionStatus::fromDb, "status"), cursor, bounded(limit));
        return new AdmissionPage(page.items().stream().map(InpatientDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public AdmissionView get(@PathVariable String id) { return InpatientDtos.view(service.getAdmission(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AdmissionView admit(@RequestBody AdmissionRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return InpatientDtos.view(service.admit(ctx, new InpatientService.AdmitInput(in.patientId(), in.bedId(), in.wardId(), in.provisionalDiagnosis(), in.admittedBy()), key));
    }

    @PostMapping("/{id}/discharge")
    public AdmissionView discharge(@PathVariable String id, @RequestBody DischargeRequest in) { return InpatientDtos.view(service.discharge(gate(), id, in.summary())); }

    @GetMapping("/{id}/nursing-notes")
    public NursingNotePage notes(@PathVariable String id, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.notes(gate(), id, cursor, bounded(limit));
        return new NursingNotePage(page.items().stream().map(n -> InpatientDtos.view(n, mapper)).toList(), page.nextCursor());
    }

    @PostMapping("/{id}/nursing-notes")
    @ResponseStatus(HttpStatus.CREATED)
    public NursingNoteView addNote(@PathVariable String id, @RequestBody NursingNoteRequest in) {
        var ctx = gate();
        String vitals = in.vitals() == null ? null : mapper.writeValueAsString(in.vitals());
        return InpatientDtos.view(service.addNote(ctx, new InpatientService.NoteInput(id, in.nurseName(), vitals, in.observation(), in.interventions())), mapper);
    }
}
