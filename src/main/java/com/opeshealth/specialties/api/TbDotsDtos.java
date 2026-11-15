package com.opeshealth.specialties.api;

import com.opeshealth.specialties.domain.TbDots;
import java.util.List;

/** Wire format of the TB DOTS API. phase / geneXpertStatus are the TypeScript string literals verbatim; status is lower-case. */
public final class TbDotsDtos {
    private TbDotsDtos() {}

    public record TbDotsRequest(String patientId, String enrollmentDate, String phase, String geneXpertStatus, Integer adherencePct, String status) {}
    public record TbDotsView(String id, String facilityId, String patientId, String enrollmentDate, String phase, String geneXpertStatus, int adherencePct, String status, String enrolledAt, long version) {}
    public record TbDotsPage(List<TbDotsView> items, String nextCursor) {}

    public static TbDotsView view(TbDots.Record r) {
        return new TbDotsView(r.id(), r.facilityId(), r.patientId(), r.enrollmentDate().toString(), r.phase().wire(), r.geneXpert().wire(), r.adherencePct(), r.status().db(), r.enrolledAt().toString(), r.version());
    }
}
