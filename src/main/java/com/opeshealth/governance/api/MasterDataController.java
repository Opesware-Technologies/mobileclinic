package com.opeshealth.governance.api;

import com.opeshealth.governance.application.masterdata.MasterDataService;
import com.opeshealth.governance.domain.masterdata.MasterData;
import com.opeshealth.governance.domain.masterdata.MasterData.*;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Module 83 Master Data Items (verification required: ISO 8000-110:2021 (master data quality, exchange of characteristic data) and DAMA-DMBOK 2 (data stewardship)). Flag api.data_master (default OFF => 404). The role is checked in the service before any body or path value is parsed.
 */
@RestController
@RequestMapping("/api/v1/master-data-items")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MasterDataController {
    public static final String FLAG = "api.data_master";

    public record RecView(String id, Map<String, String> values, String status, String createdBy, String createdAt, String updatedAt, long version) {}
    public record RecPage(List<RecView> items, String nextCursor) {}
    public record RecList(List<RecView> items) {}

    private final MasterDataService service;
    private final TenantFeatureFlags flags;

    public MasterDataController(MasterDataService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static String str(Object o) { return o == null ? null : o.toString(); }

    static RecView view(Rec r) {
        return new RecView(r.id(), r.v(), r.status().db(), r.createdBy(), r.createdAt().toString(), r.updatedAt().toString(), r.version());
    }

    @PostMapping("/items")
    @ResponseStatus(HttpStatus.CREATED)
    public RecView create(@RequestBody(required = false) Map<String, Object> in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeCreate(ctx);
        Map<String, Object> rest = in == null ? null : new LinkedHashMap<>(in);
        return view(service.create(ctx, rest, key));
    }

    @GetMapping("/items")
    public RecPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        service.authorizeRead(ctx);
        Status st = null;
        if (status != null) { try { st = Status.fromDb(status); } catch (IllegalArgumentException e) { throw new Failure(Kind.INVALID, "invalid status"); } }
        var p = service.list(ctx, st, cursor, limit);
        return new RecPage(p.items().stream().map(MasterDataController::view).toList(), p.nextCursor());
    }

    @GetMapping("/items/{id}")
    public RecView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/items/{id}/approval")
    public RecView approval(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) Map<String, Object> in) {
        TenantContext ctx = gate();
        service.authorizeTransition(ctx, "approval");
        return view(service.approval(ctx, id, ifMatch, in));
    }

    @PostMapping("/items/{id}/retirement")
    public RecView retirement(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) Map<String, Object> in) {
        TenantContext ctx = gate();
        service.authorizeTransition(ctx, "retirement");
        return view(service.retirement(ctx, id, ifMatch, in));
    }
}
