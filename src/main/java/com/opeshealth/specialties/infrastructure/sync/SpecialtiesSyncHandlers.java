package com.opeshealth.specialties.infrastructure.sync;

import com.opeshealth.platform.application.EntitySyncHandler;
import com.opeshealth.platform.application.SyncPayloads;
import com.opeshealth.platform.application.SyncRejectedException;
import com.opeshealth.platform.application.SyncService.Change;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.api.SpecialtiesDtos.HivRequest;
import com.opeshealth.specialties.api.SpecialtiesDtos.PregnancyRequest;
import com.opeshealth.specialties.application.ProgramsService;
import com.opeshealth.specialties.application.SpecialtiesException;
import com.opeshealth.specialties.domain.Programs.HivStatus;
import com.opeshealth.specialties.domain.Programs.PregnancyStatus;
import java.time.LocalDate;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/**
 * Offline-sync handlers for programme enrolments (antenatal, HIV/ART). CREATE-ONLY: the sync recordId is the idempotency key (same content replays to the
 * original, different content is rejected) and DELETE is refused (clinical records). The service MUST be built with {@code CallerTransaction}. The sync pull
 * returns the payload the client sent, so the HIV entity should only be enabled for devices whose users may read HIV data (deployment decision, see D77).
 */
public final class SpecialtiesSyncHandlers {
    private SpecialtiesSyncHandlers() {}

    public static List<EntitySyncHandler> of(ProgramsService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { return List.of(new PregnancyHandler(service, mapper, flags), new HivHandler(service, mapper, flags)); }

    private static LocalDate date(String v, String what) {
        if (v == null || v.isBlank()) return null;
        try {
            return LocalDate.parse(v);
        } catch (RuntimeException e) {
            throw new SyncRejectedException("invalid " + what);
        }
    }

    static final class PregnancyHandler implements EntitySyncHandler {
        private final ProgramsService service;
        private final JsonMapper mapper;
        private final com.opeshealth.platform.application.TenantFeatureFlags flags;

        PregnancyHandler(ProgramsService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "pregnancy_record"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            com.opeshealth.platform.application.SyncModuleGate.require(flags, ctx, "api.specialties");
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("clinical records cannot be deleted");
            PregnancyRequest in = SyncPayloads.parse(mapper, c.payloadJson(), PregnancyRequest.class);
            var status = SyncPayloads.vocab(in.status(), PregnancyStatus::fromDb, "status");
            var edd = date(in.expectedDeliveryDate(), "expectedDeliveryDate");
            SyncPayloads.run(() -> service.enrollPregnancy(ctx, new ProgramsService.PregnancyInput(in.patientId(), edd, in.gravidity(), in.parity(), status, in.riskFactors()),
                    "sync:pregnancy_record:" + c.recordId()), SpecialtiesException.class);
        }
    }

    static final class HivHandler implements EntitySyncHandler {
        private final ProgramsService service;
        private final JsonMapper mapper;
        private final com.opeshealth.platform.application.TenantFeatureFlags flags;

        HivHandler(ProgramsService service, JsonMapper mapper, com.opeshealth.platform.application.TenantFeatureFlags flags) { this.service = service; this.mapper = mapper; this.flags = flags; }

        @Override public String entity() { return "hiv_program_record"; }

        @Override
        public void apply(TenantContext ctx, Change c) {
            com.opeshealth.platform.application.SyncModuleGate.require(flags, ctx, "api.specialties");
            if ("DELETE".equals(c.action())) throw new SyncRejectedException("clinical records cannot be deleted");
            HivRequest in = SyncPayloads.parse(mapper, c.payloadJson(), HivRequest.class);
            var status = SyncPayloads.vocab(in.status(), HivStatus::fromDb, "status");
            var enrol = date(in.enrollmentDate(), "enrollmentDate");
            var art = date(in.artStartDate(), "artStartDate");
            SyncPayloads.run(() -> service.enrollHiv(ctx, new ProgramsService.HivInput(in.patientId(), enrol, art, in.regimen(), in.latestViralLoad(), in.latestCd4(), status),
                    "sync:hiv_program_record:" + c.recordId()), SpecialtiesException.class);
        }
    }
}
