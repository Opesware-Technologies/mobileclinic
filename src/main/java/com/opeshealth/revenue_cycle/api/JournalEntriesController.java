package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.revenue_cycle.api.TariffDtos.*;
import com.opeshealth.revenue_cycle.application.TariffLedgerService;
import com.opeshealth.revenue_cycle.domain.Tariffs.TransactionType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Append-only accounting journal: entries are recorded, never edited or deleted (corrections are new entries). */
@RestController
@RequestMapping("/api/v1/revenue-cycle/journal-entries")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class JournalEntriesController extends RevenueApi {
    private final TariffLedgerService service;

    public JournalEntriesController(TariffLedgerService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @GetMapping
    public JournalEntryPage list(@RequestParam(required = false) String transactionType, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.entries(gate(), parse(transactionType, TransactionType::fromDb, "transactionType"), cursor, bounded(limit));
        return new JournalEntryPage(page.items().stream().map(TariffDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public JournalEntryView get(@PathVariable String id) { return TariffDtos.view(service.getEntry(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public JournalEntryView record(@RequestBody JournalEntryRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return TariffDtos.view(service.record(ctx, new TariffLedgerService.EntryInput(parse(in.transactionType(), TransactionType::fromDb, "transactionType"), in.accountDebitCode(), in.accountDebitName(),
                in.accountCreditCode(), in.accountCreditName(), in.amountXaf(), in.referenceId(), in.description()), key));
    }
}
