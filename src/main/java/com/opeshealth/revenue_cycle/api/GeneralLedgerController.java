package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.GeneralLedgerService;
import com.opeshealth.revenue_cycle.application.GeneralLedgerService.*;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Module 55 minimal general ledger. Flag api.general_ledger (default OFF => 404). Role check runs before the body is read. */
@RestController
@RequestMapping("/api/v1/revenue-cycle/general-ledger")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class GeneralLedgerController {
    static final String FLAG = "api.general_ledger";
    private final GeneralLedgerService service;
    private final TenantFeatureFlags flags;

    public GeneralLedgerController(GeneralLedgerService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    public record AccountRequest(String code, String name, String accountType) {}
    public record AccountView(String id, String code, String name, String accountType, String createdBy, String createdAt) {}
    public record AccountPage(List<AccountView> items, String nextCursor) {}
    public record LineDto(String accountCode, String side, long amount) {}
    public record EntryRequest(String entryDate, String description, List<LineDto> lines) {}
    public record DecisionRequest(String note) {}
    public record EntryView(String id, String entryDate, String description, List<LineDto> lines, String status, String maker, String madeAt, String checker, String decidedAt, String decisionNote) {}
    public record EntryPage(List<EntryView> items, String nextCursor) {}

    private TenantContext gate(java.util.Set<String> roles) {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new RevenueException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        if (ctx.roles().stream().noneMatch(roles::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
        return ctx;
    }

    private static String key(String k) {
        if (k == null || k.isBlank()) throw new RevenueException(Kind.INVALID, "Idempotency-Key header is required");
        return k;
    }

    @GetMapping("/accounts")
    public AccountPage accounts(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.accounts(gate(GeneralLedgerService.READ_ROLES), cursor, limit);
        return new AccountPage(p.items().stream().map(GeneralLedgerController::view).toList(), p.nextCursor());
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    public AccountView createAccount(@RequestBody AccountRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate(GeneralLedgerService.WRITE_ROLES);
        return view(service.createAccount(ctx, in.code(), in.name(), in.accountType(), key(k)));
    }

    @GetMapping("/entries")
    public EntryPage entries(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        if (status != null && !java.util.Set.of("draft", "approved", "rejected").contains(status)) throw new RevenueException(Kind.INVALID, "invalid status");
        var p = service.entries(gate(GeneralLedgerService.READ_ROLES), status, cursor, limit);
        return new EntryPage(p.items().stream().map(GeneralLedgerController::view).toList(), p.nextCursor());
    }

    @GetMapping("/entries/{id}")
    public ResponseEntity<EntryView> get(@PathVariable String id) {
        var e = service.get(gate(GeneralLedgerService.READ_ROLES), id);
        return ResponseEntity.ok().eTag(e.etag()).body(view(e));
    }

    @PostMapping("/entries")
    public ResponseEntity<EntryView> propose(@RequestBody EntryRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
        var ctx = gate(GeneralLedgerService.WRITE_ROLES);
        java.time.LocalDate d;
        try { d = in.entryDate() == null ? null : java.time.LocalDate.parse(in.entryDate()); } catch (java.time.format.DateTimeParseException ex) { throw new RevenueException(Kind.INVALID, "invalid entryDate"); }
        var lines = in.lines() == null ? null : in.lines().stream().map(l -> l == null ? null : new Line(l.accountCode(), l.side(), l.amount())).toList();
        var e = service.propose(ctx, d, in.description(), lines, key(k));
        return ResponseEntity.status(HttpStatus.CREATED).eTag(e.etag()).body(view(e));
    }

    @PostMapping("/entries/{id}/approve")
    public ResponseEntity<EntryView> approve(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) DecisionRequest in) {
        var ctx = gate(GeneralLedgerService.WRITE_ROLES);
        var e = service.approve(ctx, id, ifMatch, in == null ? null : in.note());
        return ResponseEntity.ok().eTag(e.etag()).body(view(e));
    }

    @PostMapping("/entries/{id}/reject")
    public ResponseEntity<EntryView> reject(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody DecisionRequest in) {
        var ctx = gate(GeneralLedgerService.WRITE_ROLES);
        var e = service.reject(ctx, id, ifMatch, in.note());
        return ResponseEntity.ok().eTag(e.etag()).body(view(e));
    }

    static AccountView view(Account a) { return new AccountView(a.id(), a.code(), a.name(), a.accountType(), a.createdBy(), a.createdAt().toString()); }

    static EntryView view(Entry e) {
        return new EntryView(e.id(), e.entryDate().toString(), e.description(), e.lines().stream().map(l -> new LineDto(l.accountCode(), l.side(), l.amount())).toList(), e.status(), e.maker(),
                e.madeAt().toString(), e.checker(), e.decidedAt() == null ? null : e.decidedAt().toString(), e.decisionNote());
    }
}
