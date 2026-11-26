package com.opeshealth.revenue_cycle.api;

import com.opeshealth.master_catalogue.application.MasterCatalogueRepository;
import com.opeshealth.master_catalogue.application.MasterCatalogueService;
import com.opeshealth.master_catalogue.domain.MasterCatalogue;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.RevenueException;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Tenant side of the anti-duplicate master catalogue (gated by api.revenue_cycle like the clinic catalogue). Search/match/proposals = catalogue read roles; every
 * write = admin. Role checked before any body is parsed (bodies are read raw, then parsed).
 */
@RestController
@RequestMapping("/api/v1/revenue-cycle")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MasterCatalogueController extends RevenueApi {
    private final MasterCatalogueService service;
    private final com.opeshealth.revenue_cycle.application.CatalogueService catalogue;

    public MasterCatalogueController(MasterCatalogueService service, com.opeshealth.revenue_cycle.application.CatalogueService catalogue, TenantFeatureFlags flags) {
        super(flags); this.service = service; this.catalogue = catalogue;
    }

    // ---- DTOs
    public record MasterItemView(String id, String type, String name, String strength, String form, String route, String atcCode, String loincCode, String specimen, String unit,
                                 String referenceRange, String modality, String bodyPart, String category, List<String> synonyms, String status, String mergedInto, long version, String updatedAt) {}
    public record CandidateView(MasterItemView item, double score, String matchedOn, String matchedText) {}
    public record CandidatePage(List<CandidateView> items, String nextCursor) {}
    public record MatchRequest(List<MasterCatalogueService.MatchRow> rows) {}
    public record MatchResultView(int row, String type, String name, String normalized, String action, List<CandidateView> candidates) {}
    public record MatchResponse(List<MatchResultView> results) {}
    public record ProposalView(String id, String tenantId, String catalogueItemId, String type, String proposedName, String detail, String status, String masterItemId,
                               String createdAt, String createdBy, String decidedBy, String decidedAt, String note) {}
    public record ProposalPage(List<ProposalView> items, String nextCursor) {}
    public record FromMasterRequest(String masterItemId, String code, String tariffCode) {}
    public record LinkRequest(String masterItemId) {}
    public record ProposeRequest(String note) {}
    public record AutoLinkRequest(Boolean dryRun) {}
    public record ReconcileRequest(String fileName, String csv, String xlsxBase64, Boolean dryRun, List<MasterCatalogueService.Decision> decisions) {}
    public record ReconcileRowView(int row, String kind, String code, String name, String tariffCode, String action, String masterItemId, List<CandidateView> candidates, String existingItemId, String status, String reason) {}
    public record ReconcileView(boolean dryRun, List<ReconcileRowView> rows, int created, int linked, int proposed, int skipped, int rejected) {}

    static MasterItemView item(MasterCatalogue.Item i) {
        var f = i.fields();
        return new MasterItemView(i.id(), i.type().db(), f.name(), f.strength(), f.form(), f.route(), f.atcCode(), f.loincCode(), f.specimen(), f.unit(), f.referenceRange(), f.modality(), f.bodyPart(), f.category(),
                f.synonyms(), i.status().db(), i.mergedInto(), i.version(), i.updatedAt().toString());
    }

    static CandidateView candidate(MasterCatalogue.Candidate c) { return new CandidateView(item(c.item()), c.score(), c.matchedOn().db(), c.matchedText()); }

    static ProposalView proposal(MasterCatalogueRepository.Proposal p) {
        return new ProposalView(p.id(), p.tenantId(), p.catalogueItemId(), p.type().db(), p.proposedName(), p.detail(), p.status(), p.masterItemId(), p.createdAt().toString(), p.createdBy(), p.decidedBy(),
                p.decidedAt() == null ? null : p.decidedAt().toString(), p.note());
    }

    // ---- search / match
    @GetMapping("/master-catalogue/search")
    public CandidatePage search(@RequestParam(required = false) String type, @RequestParam(required = false) String q, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "10") int limit) {
        TenantContext ctx = gate(MasterCatalogueService.READ_ROLES);
        int lim = Math.max(1, Math.min(limit, 50));
        int offset;
        try { offset = cursor == null || cursor.isBlank() ? 0 : Integer.parseInt(cursor); } catch (NumberFormatException e) { throw new RevenueException(RevenueException.Kind.INVALID, "invalid cursor"); }
        if (offset < 0 || offset > 150) throw new RevenueException(RevenueException.Kind.INVALID, "invalid cursor");
        var found = service.search(ctx, type, q, offset, lim);
        List<CandidateView> page = found.stream().limit(lim).map(MasterCatalogueController::candidate).toList();
        return new CandidatePage(page, found.size() > lim ? Integer.toString(offset + lim) : null);
    }

    @PostMapping("/master-catalogue/match")
    public MatchResponse match(@RequestBody(required = false) String raw) {
        TenantContext ctx = gate(MasterCatalogueService.READ_ROLES);
        MatchRequest in = read(raw, MatchRequest.class);
        return new MatchResponse(service.match(ctx, in.rows()).stream()
                .map(r -> new MatchResultView(r.row(), r.type(), r.name(), r.normalized(), r.action(), r.candidates().stream().map(MasterCatalogueController::candidate).toList())).toList());
    }

    @GetMapping("/master-catalogue/proposals")
    public ProposalPage proposals(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate(MasterCatalogueService.READ_ROLES);
        var p = service.tenantProposals(ctx, status, cursor, bounded(limit));
        return new ProposalPage(p.items().stream().map(MasterCatalogueController::proposal).toList(), p.nextCursor());
    }

    // ---- linking (admin)
    @PostMapping("/catalogue-items/from-master")
    @ResponseStatus(HttpStatus.CREATED)
    public CatalogueDtos.CatalogueItemView fromMaster(@RequestBody(required = false) String raw) {
        TenantContext ctx = gate(MasterCatalogueService.WRITE_ROLES);
        FromMasterRequest in = read(raw, FromMasterRequest.class);
        var i = service.createFromMaster(ctx, in.masterItemId(), in.code(), in.tariffCode());
        return CatalogueDtos.view(i, service.links(ctx, List.of(i.id())).get(i.id()));
    }

    @PutMapping("/catalogue-items/{id}/master-link")
    public CatalogueDtos.CatalogueItemView link(@PathVariable String id, @RequestBody(required = false) String raw) {
        TenantContext ctx = gate(MasterCatalogueService.WRITE_ROLES);
        LinkRequest in = read(raw, LinkRequest.class);
        service.link(ctx, id, in.masterItemId());
        return itemView(ctx, id);
    }

    @DeleteMapping("/catalogue-items/{id}/master-link")
    public CatalogueDtos.CatalogueItemView unlink(@PathVariable String id) {
        TenantContext ctx = gate(MasterCatalogueService.WRITE_ROLES);
        service.unlink(ctx, id);
        return itemView(ctx, id);
    }

    @PostMapping("/catalogue-items/{id}/master-proposal")
    @ResponseStatus(HttpStatus.CREATED)
    public ProposalView propose(@PathVariable String id, @RequestBody(required = false) String raw) {
        TenantContext ctx = gate(MasterCatalogueService.WRITE_ROLES);
        ProposeRequest in = raw == null || raw.isBlank() ? new ProposeRequest(null) : read(raw, ProposeRequest.class);
        return proposal(service.propose(ctx, id, in.note()));
    }

    @PostMapping("/catalogue-items/master-links/auto")
    public MasterCatalogueService.AutoLinkResult autoLink(@RequestBody(required = false) String raw) {
        TenantContext ctx = gate(MasterCatalogueService.WRITE_ROLES);
        AutoLinkRequest in = raw == null || raw.isBlank() ? new AutoLinkRequest(true) : read(raw, AutoLinkRequest.class);
        return service.autoLink(ctx, in.dryRun() == null || in.dryRun());
    }

    @PostMapping("/catalogue-items/reconcile-import")
    public ReconcileView reconcile(@RequestBody(required = false) String raw) {
        TenantContext ctx = gate(MasterCatalogueService.WRITE_ROLES);
        ReconcileRequest in = read(raw, ReconcileRequest.class);
        var r = service.reconcileImport(ctx, in.csv(), in.xlsxBase64(), in.dryRun() == null || in.dryRun(), in.decisions());
        return new ReconcileView(r.dryRun(), r.rows().stream().map(x -> new ReconcileRowView(x.row(), x.kind(), x.code(), x.name(), x.tariffCode(), x.action(), x.masterItemId(),
                x.candidates().stream().map(MasterCatalogueController::candidate).toList(), x.existingItemId(), x.status(), x.reason())).toList(), r.created(), r.linked(), r.proposed(), r.skipped(), r.rejected());
    }

    private CatalogueDtos.CatalogueItemView itemView(TenantContext ctx, String id) {
        var i = catalogue.get(ctx, id);
        return CatalogueDtos.view(i, service.links(ctx, List.of(id)).get(id));
    }
}
