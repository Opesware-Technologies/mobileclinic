package com.opeshealth.care_plans.application;

import com.opeshealth.care_plans.domain.CarePlans.Check;
import com.opeshealth.care_plans.domain.CarePlans.DayRule;
import com.opeshealth.care_plans.domain.CarePlans.Definition;
import com.opeshealth.care_plans.domain.CarePlans.EscalationStep;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Rows of the care_plans schema as the application sees them. */
public final class CarePlanModels {
    private CarePlanModels() {}

    public record Template(String id, String code, String nameEn, String nameFr, String conditionTag, String visibility, String status, int currentVersionNo, Integer publishedVersionNo,
                           String publishedBy, Instant publishedAt, String createdBy, Instant createdAt, long version) {}
    public record TemplateVersion(String templateId, int versionNo, Definition definition, List<Check> checks, String verificationStatus, String verifiedBy, Instant verifiedAt,
                                  String verificationNote, String createdBy, Instant createdAt) {
        public boolean verified() { return "verified".equals(verificationStatus); }
    }
    public record Offering(String id, String templateId, String facilityId, Long priceXaf, String billingPeriod, String visitTypeCode, Integer slotMinutes, Integer missedGraceDays,
                           List<EscalationStep> escalationSteps, Integer capacity, String status, Instant createdAt, long version) {}
    public record Enrolment(String id, String facilityId, String patientId, String templateId, int templateVersionNo, String offeringId, String origin, String status,
                            String primaryClinicianId, List<String> careTeam, DayRule dayRule, LocalDate startDate, LocalDate endDate, String registryKind, String registryRef,
                            Instant nextVisitAt, Instant lastVisitAt, int missedCount, int seqBase, String acceptedBy, Instant acceptedAt, String statusReason, String createdBy, Instant createdAt, long version) {
        public boolean onTeam(String actor) { return actor != null && (actor.equals(primaryClinicianId) || careTeam.contains(actor)); }
    }
    public record Visit(String id, String enrolmentId, String facilityId, int seq, Instant plannedAt, String appointmentId, String status, String bookingError, boolean cancelPending, Instant missedAt,
                        int escalationStep, String followUpId, long version) {}
    public record CheckResult(String id, String enrolmentId, String visitId, String checkCode, BigDecimal valueNum, String valueText, String source, String sourceRef, String recordedBy, Instant recordedAt) {}
    public record Refill(String id, String enrolmentId, LocalDate dueDate, String status, Instant collectedAt, String dispenseRef, String recordedBy, long version) {}
    public record Review(String id, String enrolmentId, String facilityId, String period, String status, String summary, String decisions, String followUpId, String signedBy,
                         Instant signedAt, Instant createdAt, long version) {}
    public record Subscription(String id, String enrolmentId, String offeringId, String facilityId, String patientId, String status, Long amountXaf, String billingPeriod,
                               LocalDate periodStart, LocalDate periodEnd, String invoiceId, String paidInvoiceId, String collectionId, Instant remindedAt, Instant createdAt, long version) {}
    public record ChatLink(String enrolmentId, String openedBy, Instant openedAt, Instant closedAt) {}
    public record Disclosure(java.util.UUID id, String facilityId, String conversationId, String messageId, String discloserActor, String discloserRole, String recipientActor,
                             String recipientRole, String patientId, String itemType, String itemId, String purposeCode, String purposeText, Instant sharedAt, Instant firstViewedAt) {}
    public record Page<T>(List<T> items, String nextCursor) {}
}
