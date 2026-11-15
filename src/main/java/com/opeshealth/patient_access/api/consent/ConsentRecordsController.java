package com.opeshealth.patient_access.api.consent;

import com.opeshealth.patient_access.application.consent.ConsentRegister;
import com.opeshealth.platform.api.FormRegisterApiSupport;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegisterService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Gated by property opes.api.v1.enabled and per-tenant flag {@value ConsentRegister#FLAG} (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/patient-access/consent-records")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ConsentRecordsController extends FormRegisterApiSupport {

    public ConsentRecordsController(@Qualifier("consentFormRegister") FormRegisterService service, TenantFeatureFlags flags) {
        super(service, flags, ConsentRegister.FLAG);
    }

    @GetMapping
    public PageView list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String formType, @RequestParam(required = false) String stage,
                         @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return doList(patientId, formType, stage, cursor, limit);
    }

    @GetMapping("/summary")
    public SummaryView summary() { return doSummary(); }

    @GetMapping("/{id}")
    public RecordView get(@PathVariable String id) { return doGet(id); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RecordView create(@RequestBody(required = false) CreateBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) { return doCreate(in, key); }

    @PutMapping("/{id}")
    public RecordView update(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) UpdateBody in) { return doUpdate(id, ifMatch, in); }

    @PostMapping("/{id}/advance")
    public RecordView advance(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) AdvanceBody in) { return doAdvance(id, ifMatch, in); }

    @PostMapping("/{id}/withdraw")
    public RecordView withdraw(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) WithdrawBody in) { return doWithdraw(id, ifMatch, in); }
}
