package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.application.WorkflowService;
import com.opeshealth.hospital_operations.domain.Workflow.WorkItem;
import java.util.List;
import java.util.Map;

public final class WorkflowDtos {
    private WorkflowDtos() {}

    public record WorkItemView(String id, String facilityId, String queue, String patientId, String patientName, String refType, String refId, String title, String priority, Integer quantity, Map<String, String> detail,
                               String status, String createdAt, String completedAt, long version) {}
    public record WorkItemPage(List<WorkItemView> items, String nextCursor) {}
    public record CheckInRequest(String patientId) {}
    public record AdmissionRequestRequest(String patientId, String provisionalDiagnosis, String wardCategory) {}
    public record DispenseView(WorkItemView item, int requested, int deducted, int missing, boolean unpriced, boolean replay) {}
    public record AdministrationRequest(String patientId, String kind, String itemRef, String description, int quantity) {}
    public record AdministrationView(String id, String patientId, String kind, String itemRef, int quantity, String invoiceId, boolean unpriced, boolean replay) {}

    public record BedAssignmentRequest(String bedId, String wardId) {}
    public record BedAssignmentView(WorkItemView item, String admissionId, String bedId, String wardId, boolean replay) {}

    static BedAssignmentView view(WorkflowService.BedAssignment b) { return new BedAssignmentView(view(b.item()), b.admissionId(), b.bedId(), b.wardId(), b.replay()); }

    static WorkItemView view(WorkItem i) {
        return new WorkItemView(i.id(), i.facilityId(), i.queue().db(), i.patientId(), i.patientName(), i.refType(), i.refId(), i.title(), i.priority().db(), i.quantity(), i.detail(), i.status().db(), i.createdAt().toString(),
                i.completedAt() == null ? null : i.completedAt().toString(), i.version());
    }

    static DispenseView view(WorkflowService.DispenseOutcome o) { return new DispenseView(view(o.item()), o.requested(), o.deducted(), o.missing(), o.unpriced(), o.replay()); }
}
