package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.domain.Emergency.*;
import java.util.List;

/** Wire format of the emergency broadcast API: the TypeScript EmergencyBroadcast shape (acknowledgedBy[].timestamp, checklist[].checkedBy/checkedAt) plus the server-owned {@code delivery}. */
public final class EmergencyDtos {
    private EmergencyDtos() {}

    public record TriggerRequest(String facilityId, String codeType, String title, String location, String wardId, String patientId, String patientName, String initiatorName, String initiatorRole, String notes) {}
    public record AcknowledgeRequest(String responderName, String role) {}
    public record ToggleRequest(String responderName) {}
    public record StandDownRequest(String resolverName) {}

    public record AckView(String name, String role, String timestamp) {}
    public record ChecklistView(String id, String label, boolean checked, String checkedBy, String checkedAt) {}
    public record BroadcastView(String id, String facilityId, String codeType, String title, String location, String wardId, String patientId, String patientName, String initiatorName, String initiatorRole,
                                String initiatedAt, String notes, String status, List<AckView> acknowledgedBy, List<ChecklistView> checklist, String resolvedAt, String resolvedBy, String delivery, long version) {}
    public record BroadcastPage(List<BroadcastView> items, String nextCursor) {}

    public static BroadcastView view(Broadcast b) {
        return new BroadcastView(b.id(), b.facilityId(), b.codeType().db(), b.title(), b.location(), b.wardId(), b.patientId(), b.patientName(), b.initiatorName(), b.initiatorRole(), b.initiatedAt().toString(), b.notes(),
                b.status().db(), b.acknowledgedBy().stream().map(a -> new AckView(a.name(), a.role(), a.at().toString())).toList(),
                b.checklist().stream().map(c -> new ChecklistView(c.id(), c.label(), c.checked(), c.checkedBy(), c.checkedAt() == null ? null : c.checkedAt().toString())).toList(),
                b.resolvedAt() == null ? null : b.resolvedAt().toString(), b.resolvedBy(), b.delivery().db(), b.version());
    }
}
