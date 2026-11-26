package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.revenue_cycle.api.CatalogueDtos.*;
import com.opeshealth.revenue_cycle.application.CatalogueCsv;
import com.opeshealth.revenue_cycle.application.CatalogueService;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.domain.Catalogue.Kind;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** The clinic's own medication / lab test / imaging / service / bed catalogues (D372). Gated by api.revenue_cycle (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/revenue-cycle/catalogue-items")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class CatalogueItemsController extends RevenueApi {
    private final CatalogueService service;
    private final com.opeshealth.master_catalogue.application.MasterCatalogueService master;

    public CatalogueItemsController(CatalogueService service, com.opeshealth.master_catalogue.application.MasterCatalogueService master, TenantFeatureFlags flags) { super(flags); this.service = service; this.master = master; }

    private List<CatalogueItemView> views(com.opeshealth.platform.domain.TenantContext ctx, List<com.opeshealth.revenue_cycle.domain.Catalogue.Item> items) {
        var links = master.links(ctx, items.stream().map(com.opeshealth.revenue_cycle.domain.Catalogue.Item::id).toList());
        return items.stream().map(i -> CatalogueDtos.view(i, links.get(i.id()))).toList();
    }

    private CatalogueItemView view(com.opeshealth.platform.domain.TenantContext ctx, com.opeshealth.revenue_cycle.domain.Catalogue.Item i) { return views(ctx, List.of(i)).get(0); }

    @GetMapping
    public CatalogueItemPage list(@RequestParam(required = false) String kind, @RequestParam(required = false) Boolean active, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        var page = service.list(ctx, parse(kind, Kind::fromDb, "kind"), active, cursor, bounded(limit));
        if (cursor == null && ctx.roles().stream().anyMatch(com.opeshealth.master_catalogue.application.MasterCatalogueService.WRITE_ROLES::contains)) master.syncDecisions(ctx);
        return new CatalogueItemPage(views(ctx, page.items()), page.nextCursor());
    }

    @GetMapping("/{id}")
    public CatalogueItemView get(@PathVariable String id) { var ctx = gate(); return view(ctx, service.get(ctx, id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CatalogueItemView create(@RequestBody CatalogueItemRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireWriteRole(ctx);
        requireKey(key);
        return view(ctx, service.create(ctx, new CatalogueService.ItemInput(parse(in.kind(), Kind::fromDb, "kind"), in.code(), in.name(), in.tariffCode()), key));
    }

    @PutMapping("/{id}")
    public CatalogueItemView update(@PathVariable String id, @RequestBody CatalogueItemUpdateRequest in) {
        var ctx = gate();
        return view(ctx, service.update(ctx, id, new CatalogueService.ItemUpdate(in.version(), in.name(), in.tariffCode(), in.active())));
    }

    /** JSON or CSV import (also the path for catalogue data exported from the TypeScript app): upsert by (kind, code), idempotent, all-or-nothing. */
    @PostMapping("/import")
    public CatalogueImportView importItems(@RequestBody CatalogueImportRequest in) {
        var ctx = gate();
        service.requireWriteRole(ctx);
        List<CatalogueService.ImportRow> rows;
        if (in.csv() != null && !in.csv().isBlank()) {
            try { rows = CatalogueCsv.parse(in.csv()); } catch (IllegalArgumentException e) { throw new RevenueException(RevenueException.Kind.INVALID, e.getMessage()); }
        } else if (in.items() != null) {
            rows = in.items().stream().map(r -> new CatalogueService.ImportRow(r.kind(), r.code(), r.name(), r.tariffCode(), r.active())).toList();
        } else throw new RevenueException(RevenueException.Kind.INVALID, "provide items or csv");
        // dryRun (D766): the would-be created / updated / unchanged / rejected counts; nothing is written
        var r = service.importItems(ctx, rows, Boolean.TRUE.equals(in.dryRun()));
        return new CatalogueImportView(r.created(), r.updated(), r.unchanged(), r.dryRun(), r.rejected(), r.rejects().stream().map(x -> new CatalogueImportReject(x.row(), x.reason())).toList(), r.rejectsTruncated());
    }
}
