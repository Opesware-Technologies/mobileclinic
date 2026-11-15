package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.*;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.forms.FormRegisterService;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Shared HTTP behaviour of a form register (D500): per-tenant flag gate (default OFF => 404), Idempotency-Key on create, If-Match on writes. No domain rules. */
public abstract class FormRegisterApiSupport {
    public record CreateBody(String patientId, String facilityId, String formType, String formVersion, Map<String, Object> answers, String notes) {}
    public record UpdateBody(Map<String, Object> answers, String notes) {}
    public record AdvanceBody(String toStage, List<Signatory> signatories) {}
    public record WithdrawBody(String reason) {}
    public record RecordView(String id, String facilityId, String patientId, String formType, String formVersion, String stage, JsonNode answers, String notes,
                             List<Signatory> signatories, String signedBy, String signedAt, String withdrawnBy, String withdrawnAt, String createdBy, String createdAt, String updatedAt, long version) {}
    public record PageView(List<RecordView> items, String nextCursor) {}
    public record SummaryView(List<Count> counts) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final FormRegisterService service;
    private final TenantFeatureFlags flags;
    private final String flag;

    protected FormRegisterApiSupport(FormRegisterService service, TenantFeatureFlags flags, String flag) {
        this.service = service; this.flags = flags; this.flag = flag;
    }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, flag)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static String s(Object o) { return o == null ? null : o.toString(); }

    protected static RecordView view(FormRecord r) {
        return new RecordView(r.id(), r.facilityId(), r.patientId(), r.formType(), r.formVersion(), r.stage(), JSON.readTree(r.answersJson()), r.notes(), r.signatories(),
                r.signedByActor(), s(r.signedAt()), r.withdrawnByActor(), s(r.withdrawnAt()), r.createdByActor(), s(r.createdAt()), s(r.updatedAt()), r.version());
    }

    protected PageView doList(String patientId, String formType, String stage, String cursor, int limit) {
        Page p = service.list(gate(), new Filter(patientId, formType, stage), cursor, limit);
        return new PageView(p.items().stream().map(FormRegisterApiSupport::view).toList(), p.nextCursor());
    }

    protected RecordView doGet(String id) { return view(service.get(gate(), id)); }

    protected SummaryView doSummary() { return new SummaryView(service.counts(gate())); }

    protected RecordView doCreate(CreateBody in, String key) {
        TenantContext ctx = gate();
        service.authorizeWrite(ctx);
        if (key == null || key.isBlank()) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        CreateInput ci = in == null ? null : new CreateInput(in.patientId(), in.facilityId(), in.formType(), in.formVersion(), in.answers(), in.notes());
        return view(service.create(ctx, ci, key));
    }

    protected RecordView doUpdate(String id, long ifMatch, UpdateBody in) {
        return view(service.update(gate(), id, ifMatch, in == null ? null : new UpdateInput(in.answers(), in.notes())));
    }

    protected RecordView doAdvance(String id, long ifMatch, AdvanceBody in) {
        return view(service.advance(gate(), id, ifMatch, in == null ? null : in.toStage(), in == null ? null : in.signatories()));
    }

    protected RecordView doWithdraw(String id, long ifMatch, WithdrawBody in) {
        return view(service.withdraw(gate(), id, ifMatch, in == null ? null : in.reason()));
    }
}
