package com.opeshealth.public_health.api;

import com.opeshealth.public_health.domain.Alert;
import java.util.List;

public final class PublicHealthDtos {
    private PublicHealthDtos() {}

    public record AlertRequest(String title, String category, String severity, String description, String region, String actionRequired, String facilityId) {}
    public record AlertView(String id, String facilityId, String title, String category, String severity, String publishedDate, String description, String region, String actionRequired, long version) {}
    public record AlertPage(List<AlertView> items, String nextCursor) {}

    public static AlertView view(Alert a) {
        return new AlertView(a.id(), a.facilityId(), a.title(), a.category().db(), a.severity().db(), a.publishedDate().toString(), a.description(), a.region(), a.actionRequired(), a.version());
    }
}
