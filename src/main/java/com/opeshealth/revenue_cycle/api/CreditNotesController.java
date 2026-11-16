package com.opeshealth.revenue_cycle.api;

import com.opeshealth.revenue_cycle.application.CreditNoteService;
import com.opeshealth.revenue_cycle.application.CreditNoteService.*;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Credit notes and voids (module 51). Flag api.credit_notes (default OFF => 404). Maker-checker: the proposer cannot approve. */
@RestController
@RequestMapping("/api/v1/revenue-cycle/credit-notes")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class CreditNotesController {
    public record ProposeRequest(String invoiceId, String kind, Long amountXaf, String reason, String debitCode, String debitName, String creditCode, String creditName) {}
    public record DecisionRequest(String note) {}
    public record CreditNoteView(String id, String facilityId, String invoiceId, String noteNumber, String kind, long amountXaf, String reason, String debitCode, String debitName, String creditCode, String creditName,
                                 String invoiceSnapshot, String status, String maker, String madeAt, String checker, String decidedAt, String decisionNote, String journalEntryId) {}

    private final CreditNoteService service;
    private final TenantFeatureFlags flags;

    public CreditNotesController(CreditNoteService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private com.opeshealth.platform.domain.TenantContext gate() {
        var ctx = com.opeshealth.platform.application.TenantContextHolder.require();
        if (!flags.isEnabled(ctx, "api.credit_notes")) throw new com.opeshealth.revenue_cycle.application.RevenueException(com.opeshealth.revenue_cycle.application.RevenueException.Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static CreditNoteView view(CreditNote c) {
        return new CreditNoteView(c.id(), c.facilityId(), c.invoiceId(), c.noteNumber(), c.kind(), c.amountXaf(), c.reason(), c.debitCode(), c.debitName(), c.creditCode(), c.creditName(), c.invoiceSnapshot(), c.status(), c.maker(),
                c.madeAt().toString(), c.checker(), c.decidedAt() == null ? null : c.decidedAt().toString(), c.decisionNote(), c.appliedRef());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreditNoteView propose(@RequestBody ProposeRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        if (key == null || key.isBlank()) throw new com.opeshealth.revenue_cycle.application.RevenueException(com.opeshealth.revenue_cycle.application.RevenueException.Kind.INVALID, "Idempotency-Key header is required");
        return view(service.propose(ctx, new Proposal(in.invoiceId(), in.kind(), in.amountXaf(), in.reason(), in.debitCode(), in.debitName(), in.creditCode(), in.creditName()), key));
    }

    @GetMapping
    public List<CreditNoteView> list(@RequestParam(required = false) String invoiceId, @RequestParam(required = false) String status, @RequestParam(defaultValue = "50") int limit) { return service.list(gate(), invoiceId, status, limit).stream().map(CreditNotesController::view).toList(); }

    @GetMapping("/{id}")
    public CreditNoteView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/{id}/approve")
    public CreditNoteView approve(@PathVariable String id, @RequestBody(required = false) DecisionRequest in) { return view(service.approve(gate(), id, in == null ? null : in.note())); }

    @PostMapping("/{id}/reject")
    public CreditNoteView reject(@PathVariable String id, @RequestBody DecisionRequest in) { return view(service.reject(gate(), id, in.note())); }
}
