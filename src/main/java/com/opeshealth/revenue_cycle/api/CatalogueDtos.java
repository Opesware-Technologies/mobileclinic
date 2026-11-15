package com.opeshealth.revenue_cycle.api;

import com.opeshealth.revenue_cycle.domain.Catalogue.Item;
import java.util.List;

public final class CatalogueDtos {
    private CatalogueDtos() {}

    public record CatalogueItemRequest(String kind, String code, String name, String tariffCode) {}
    public record CatalogueItemUpdateRequest(long version, String name, String tariffCode, Boolean active) {}
    public record CatalogueImportRow(String kind, String code, String name, String tariffCode, Boolean active) {}
    /** Either {@code items} (JSON) or {@code csv} (header kind,code,name,tariffCode[,active]). */
    public record CatalogueImportRequest(List<CatalogueImportRow> items, String csv, Boolean dryRun) {}
    public record CatalogueImportReject(int row, String reason) {}
    public record CatalogueImportView(int created, int updated, int unchanged, boolean dryRun, int rejected, List<CatalogueImportReject> rejects, boolean rejectsTruncated) {}
    public record CatalogueItemView(String id, String kind, String code, String name, String tariffCode, boolean active, String createdAt, String updatedAt, long version) {}
    public record CatalogueItemPage(List<CatalogueItemView> items, String nextCursor) {}

    static CatalogueItemView view(Item i) {
        return new CatalogueItemView(i.id(), i.kind().db(), i.code(), i.name(), i.tariffCode(), i.active(), i.createdAt().toString(), i.updatedAt().toString(), i.version());
    }
}
