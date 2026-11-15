package com.opeshealth.registers.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.registers.api.RegistersDtos.*;
import com.opeshealth.registers.application.RegistersException;
import com.opeshealth.registers.application.RegistersException.Kind;
import com.opeshealth.registers.application.RegistersService;
import com.opeshealth.registers.application.RegistersService.CatalogueInput;
import com.opeshealth.registers.application.RegistersService.RecordChange;
import com.opeshealth.registers.application.RegistersService.RecordInput;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** The seven operations every register module exposes; one thin subclass per module supplies the path and flag. */
public abstract class RegistersController extends RegistersApi {
    private final RegistersService service;
    private final String module;

    protected RegistersController(String module, RegistersService service, TenantFeatureFlags flags) {
        super(flags, "api." + module);
        this.service = service;
        this.module = module;
    }

    @GetMapping("/records")
    public RecordPage list(@RequestParam(required = false) String formKey, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        var page = service.list(ctx, module, formKey, status, cursor, bounded(limit));
        return new RecordPage(page.items().stream().map(RegistersDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/records/{id}")
    public RecordView get(@PathVariable String id) { return RegistersDtos.view(service.get(gate(), module, id)); }

    @PostMapping("/records")
    @ResponseStatus(HttpStatus.CREATED)
    public RecordView create(@RequestBody RecordRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return RegistersDtos.view(service.create(ctx, module, new RecordInput(in.formKey(), in.facilityId(), in.title(), in.subjectRef(), in.data()), key));
    }

    @PatchMapping("/records/{id}")
    public RecordView update(@PathVariable String id, @RequestBody RecordUpdate in) {
        var ctx = gate();
        if (in.expectedVersion() == null) throw new RegistersException(Kind.INVALID, "expectedVersion is required");
        return RegistersDtos.view(service.update(ctx, module, id, new RecordChange(in.title(), in.data(), in.status(), in.expectedVersion())));
    }

    @GetMapping("/catalogue-entries")
    public CataloguePage catalogue(@RequestParam(required = false) String catalogueKey, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.catalogue(gate(), module, catalogueKey, cursor, bounded(limit));
        return new CataloguePage(page.items().stream().map(RegistersDtos::view).toList(), page.nextCursor());
    }

    @PostMapping("/catalogue-entries")
    @ResponseStatus(HttpStatus.CREATED)
    public CatalogueView addCatalogue(@RequestBody CatalogueRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return RegistersDtos.view(service.addCatalogue(ctx, module, new CatalogueInput(in.catalogueKey(), in.code(), in.labelEn(), in.labelFr()), key));
    }

    @GetMapping("/reports/counts")
    public Counts counts() {
        var ctx = gate();
        return new Counts(module, service.counts(ctx, module).stream().map(c -> new CountRow(c.formKey(), c.status(), c.count())).toList());
    }
}
