package com.opeshealth.revenue_cycle.api;

import com.opeshealth.control_plane.domain.ControlPlane;
import com.opeshealth.master_catalogue.application.MasterCatalogueService;
import com.opeshealth.master_catalogue.domain.MasterCatalogue;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.RevenueException;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Platform-owner side of the master catalogue. Product "platform" (no API key reaches it). Flag api.platform_admin on the caller's tenant (404 when off), then the
 * platform_admin role (403) BEFORE any body is read. Every change is versioned (history) and audited.
 */
@RestController
@RequestMapping("/api/v1/platform/control-plane/master-catalogue")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PlatformMasterCatalogueController {
    public record MasterItemRequest(String type, String name, String strength, String form, String route, String atcCode, String loincCode, String specimen, String unit, String referenceRange,
                                    String modality, String bodyPart, String category, List<String> synonyms, Long version, String status) {
        MasterCatalogue.Fields fields() {
            try { return new MasterCatalogue.Fields(name, strength, form, route, atcCode, loincCode, specimen, unit, referenceRange, modality, bodyPart, category, synonyms); }
            catch (MasterCatalogue.ValidationException e) { throw new RevenueException(RevenueException.Kind.INVALID, e.getMessage()); }
        }
    }
    public record MergeRequest(String intoId) {}
    public record ImportRequest(String csv, String xlsxBase64, Boolean dryRun) {}
    public record DecisionRequest(String action, String masterItemId, MasterItemRequest item, String note) {}
    public record MasterItemPage(List<MasterCatalogueController.MasterItemView> items, String nextCursor) {}
    public record HistoryView(long id, long version, String action, String actor, String at, String snapshot) {}
    public record HistoryPage(List<HistoryView> items, String nextCursor) {}

    private final MasterCatalogueService service;
    private final TenantFeatureFlags flags;

    public PlatformMasterCatalogueController(MasterCatalogueService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, ControlPlane.FLAG)) throw new RevenueException(RevenueException.Kind.NOT_FOUND, "control plane is not enabled for this tenant");
        service.requirePlatform(ctx);
        return ctx;
    }

    private static int bounded(int limit) { return Math.max(1, Math.min(limit, 200)); }

    @GetMapping("/items")
    public MasterItemPage items(@RequestParam(required = false) String type, @RequestParam(required = false) String status, @RequestParam(required = false) String q,
                                @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.listItems(gate(), type, status, q, cursor, bounded(limit));
        return new MasterItemPage(p.items().stream().map(MasterCatalogueController::item).toList(), p.nextCursor());
    }

    @PostMapping("/items")
    @ResponseStatus(HttpStatus.CREATED)
    public MasterCatalogueController.MasterItemView create(@RequestBody(required = false) String raw) {
        var ctx = gate();
        MasterItemRequest in = RevenueApi.read(raw, MasterItemRequest.class);
        return MasterCatalogueController.item(service.create(ctx, new MasterCatalogueService.ItemInput(in.type(), in.fields())));
    }

    @PutMapping("/items/{id}")
    public MasterCatalogueController.MasterItemView update(@PathVariable String id, @RequestBody(required = false) String raw) {
        var ctx = gate();
        MasterItemRequest in = RevenueApi.read(raw, MasterItemRequest.class);
        if (in.version() == null) throw new RevenueException(RevenueException.Kind.INVALID, "version is required");
        return MasterCatalogueController.item(service.update(ctx, id, in.version(), in.fields(), in.status()));
    }

    @PostMapping("/items/{id}/merge")
    public MasterCatalogueController.MasterItemView merge(@PathVariable String id, @RequestBody(required = false) String raw) {
        var ctx = gate();
        return MasterCatalogueController.item(service.merge(ctx, id, RevenueApi.read(raw, MergeRequest.class).intoId()));
    }

    @GetMapping("/items/{id}/history")
    public HistoryPage history(@PathVariable String id, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.history(gate(), id, cursor, bounded(limit));
        return new HistoryPage(p.items().stream().map(h -> new HistoryView(h.id(), h.version(), h.action(), h.actor(), h.at().toString(), h.snapshot())).toList(), p.nextCursor());
    }

    @PostMapping("/import")
    public MasterCatalogueService.ImportMasterResult importItems(@RequestBody(required = false) String raw) {
        var ctx = gate();
        ImportRequest in = RevenueApi.read(raw, ImportRequest.class);
        return service.importMaster(ctx, in.csv(), in.xlsxBase64(), in.dryRun() == null || in.dryRun());
    }

    @GetMapping("/proposals")
    public MasterCatalogueController.ProposalPage proposals(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.platformProposals(gate(), status, cursor, bounded(limit));
        return new MasterCatalogueController.ProposalPage(p.items().stream().map(MasterCatalogueController::proposal).toList(), p.nextCursor());
    }

    @PostMapping("/proposals/{id}/decision")
    public MasterCatalogueController.ProposalView decide(@PathVariable String id, @RequestBody(required = false) String raw) {
        var ctx = gate();
        DecisionRequest in = RevenueApi.read(raw, DecisionRequest.class);
        var item = in.item() == null ? null : new MasterCatalogueService.ItemInput(in.item().type(), in.item().name() == null ? null : in.item().fields());
        return MasterCatalogueController.proposal(service.decide(ctx, id, in.action(), in.masterItemId(), item, in.note()));
    }
}
