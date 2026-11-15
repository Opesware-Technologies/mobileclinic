package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.api.RegisterDtos.*;
import com.opeshealth.hospital_operations.application.OperationsException;
import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.hospital_operations.application.RegisterService;
import com.opeshealth.hospital_operations.domain.Registers.FieldDef;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * The eleven operations shared by every operational-register module (D600). A subclass supplies the module key and its URL; the flag is
 * {@code api.<module>} (default OFF => 404). Every write checks the role BEFORE the body is looked at.
 */
abstract class RegisterApi {
    private final RegisterService service;
    private final TenantFeatureFlags flags;
    private final String module;

    RegisterApi(RegisterService service, TenantFeatureFlags flags, String module) { this.service = service; this.flags = flags; this.module = module; }

    TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, "api." + module)) throw new OperationsException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static int bounded(int limit) { return Math.max(1, Math.min(limit, 200)); }

    private static String key(String k) {
        if (k == null || k.isBlank()) throw new OperationsException(Kind.INVALID, "Idempotency-Key header is required");
        return k;
    }

    private static List<FieldDef> fields(List<FieldRequest> in) {
        if (in == null) return null;
        try {
            return in.stream().map(f -> new FieldDef(f.name(), f.type(), Boolean.TRUE.equals(f.required()), f.choices())).toList();
        } catch (com.opeshealth.hospital_operations.domain.Registers.RegisterValidationException e) {
            throw new OperationsException(Kind.INVALID, e.getMessage());
        }
    }

    private static RegisterService.ItemInput input(ItemRequest in) {
        return new RegisterService.ItemInput(in.code(), in.name(), in.active(), in.flow(), fields(in.fields()), in.minValue(), in.maxValue(), in.requiresReleaseCheck());
    }

    // ---- record-type catalogue -------------------------------------------------------------------------------------------
    @GetMapping("/catalogue")
    public ItemPage items(@RequestParam(required = false) Boolean active, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.items(gate(), module, active, cursor, bounded(limit));
        return new ItemPage(page.items().stream().map(RegisterDtos::view).toList(), page.nextCursor());
    }

    @PostMapping("/catalogue")
    @ResponseStatus(HttpStatus.CREATED)
    public ItemView createItem(@RequestBody ItemRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String idem) {
        var ctx = gate();
        service.requireManage(ctx);
        return RegisterDtos.view(service.createItem(ctx, module, input(in), key(idem)));
    }

    @PutMapping("/catalogue/{id}")
    public ItemView updateItem(@PathVariable String id, @RequestBody ItemRequest in) {
        var ctx = gate();
        service.requireManage(ctx);
        if (in.version() == null) throw new OperationsException(Kind.INVALID, "version is required");
        return RegisterDtos.view(service.updateItem(ctx, module, id, input(in), in.version()));
    }

    // ---- records ---------------------------------------------------------------------------------------------------------
    @GetMapping("/records")
    public RecordPage records(@RequestParam(required = false) String kind, @RequestParam(required = false) String status, @RequestParam(required = false) Boolean flagged, @RequestParam(required = false) String from,
                              @RequestParam(required = false) String to, @RequestParam(required = false) String subjectRef, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        service.requireRead(ctx);
        var page = service.list(ctx, module, kind, status, flagged, OperationsApi.instant(from, "from"), OperationsApi.instant(to, "to"), subjectRef, cursor, bounded(limit));
        return new RecordPage(page.items().stream().map(RegisterDtos::view).toList(), page.nextCursor());
    }

    @PostMapping("/records")
    @ResponseStatus(HttpStatus.CREATED)
    public RecordView create(@RequestBody RecordRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String idem) {
        var ctx = gate();
        service.requireWrite(ctx);
        return RegisterDtos.view(service.createRecord(ctx, module, new RegisterService.RecordInput(in.facilityId(), in.kind(), in.title(), in.subjectRef(), OperationsApi.instant(in.occurredAt(), "occurredAt"),
                in.quantity(), in.unit(), in.payload(), in.linkedRecordId()), key(idem)));
    }

    @GetMapping("/records/{id}")
    public RecordView get(@PathVariable String id) { return RegisterDtos.view(service.get(gate(), module, id)); }

    @PutMapping("/records/{id}")
    public RecordView update(@PathVariable String id, @RequestBody RecordUpdate in) {
        var ctx = gate();
        service.requireWrite(ctx);
        return RegisterDtos.view(service.updateRecord(ctx, module, id, new RegisterService.RecordEdit(in.title(), in.subjectRef(), OperationsApi.instant(in.occurredAt(), "occurredAt"), in.quantity(), in.unit(), in.payload(), in.version())));
    }

    @PostMapping("/records/{id}/transitions")
    public RecordView transition(@PathVariable String id, @RequestBody TransitionRequest in) {
        var ctx = gate();
        service.requireWrite(ctx);
        if (in.to() == null || in.to().isBlank()) throw new OperationsException(Kind.INVALID, "to is required");
        return RegisterDtos.view(service.transition(ctx, module, id, in.to(), in.note()));
    }

    @GetMapping("/records/{id}/history")
    public HistoryView history(@PathVariable String id) { return new HistoryView(service.history(gate(), module, id).stream().map(RegisterDtos::view).toList()); }

    // ---- reports ---------------------------------------------------------------------------------------------------------
    @GetMapping("/reports/summary")
    public SummaryView summary(@RequestParam(required = false) String from, @RequestParam(required = false) String to) {
        var ctx = gate();
        service.requireRead(ctx);
        var rows = service.summary(ctx, module, OperationsApi.instant(from, "from"), OperationsApi.instant(to, "to"));
        return new SummaryView(module, rows.stream().map(r -> new SummaryGroup(r.kind(), r.status(), r.unit(), r.count(), r.totalQuantity(), r.flaggedCount())).toList());
    }

    @GetMapping("/reports/status-times")
    public TimedRecordPage statusTimes(@RequestParam(required = false) String from, @RequestParam(required = false) String to, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        service.requireRead(ctx);
        Instant f = OperationsApi.instant(from, "from"), t = OperationsApi.instant(to, "to");
        var page = service.statusTimes(ctx, module, f, t, cursor, bounded(limit));
        return new TimedRecordPage(page.items().stream().map(x -> new TimedRecordView(x.record().id(), x.record().kind(), x.record().status(), x.record().occurredAt().toString(),
                x.history().stream().map(RegisterDtos::view).toList())).toList(), page.nextCursor());
    }
}
