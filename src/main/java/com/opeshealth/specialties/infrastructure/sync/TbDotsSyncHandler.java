package com.opeshealth.specialties.infrastructure.sync;

import com.opeshealth.platform.application.EntitySyncHandler;
import com.opeshealth.platform.application.SyncModuleGate;
import com.opeshealth.platform.application.SyncPayloads;
import com.opeshealth.platform.application.SyncRejectedException;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.api.TbDotsDtos.TbDotsRequest;
import com.opeshealth.specialties.application.SpecialtiesException;
import com.opeshealth.specialties.application.TbDotsService;
import com.opeshealth.specialties.domain.TbDots;
import java.time.LocalDate;
import tools.jackson.databind.json.JsonMapper;

/** Offline-sync handler for TB DOTS enrolments. CREATE-ONLY; recordId is the idempotency key; DELETE refused (clinical records). Service MUST use CallerTransaction. */
public final class TbDotsSyncHandler implements EntitySyncHandler {
    private final TbDotsService service;
    private final JsonMapper mapper;
    private final TenantFeatureFlags flags;

    public TbDotsSyncHandler(TbDotsService service, JsonMapper mapper, TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

    @Override public String entity() { return "tb_dots_record"; }

    @Override
    public void apply(TenantContext ctx, Change c) {
        SyncModuleGate.require(flags, ctx, "api.specialties");
        if ("DELETE".equals(c.action())) throw new SyncRejectedException("clinical records cannot be deleted");
        TbDotsRequest in = SyncPayloads.parse(mapper, c.payloadJson(), TbDotsRequest.class);
        var phase = SyncPayloads.vocab(in.phase(), TbDots.Phase::fromWire, "phase");
        var gx = SyncPayloads.vocab(in.geneXpertStatus(), TbDots.GeneXpert::fromWire, "geneXpertStatus");
        var status = SyncPayloads.vocab(in.status(), TbDots.Status::fromDb, "status");
        LocalDate date;
        try { date = in.enrollmentDate() == null || in.enrollmentDate().isBlank() ? null : LocalDate.parse(in.enrollmentDate()); } catch (RuntimeException e) { throw new SyncRejectedException("invalid enrollmentDate"); }
        SyncPayloads.run(() -> service.enroll(ctx, new TbDotsService.Input(in.patientId(), date, phase, gx, in.adherencePct(), status), "sync:tb_dots_record:" + c.recordId()), SpecialtiesException.class);
    }
}
