package com.opeshealth.care_plans.application;

import com.opeshealth.care_plans.application.CarePlanModels.*;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Ports of the care_plans module. Every adapter of another module goes through that module's PUBLIC application API only. */
public final class CarePlanPorts {
    private CarePlanPorts() {}

    /** JdbcTemplate store; every statement filters by tenant explicitly AND runs under forced RLS. */
    public interface Store {
        // templates
        Page<Template> templates(String t, String status, String cursor, int limit);
        Optional<Template> template(String t, String id, boolean forUpdate);
        boolean templateCodeExists(String t, String code);
        void insertTemplate(String t, Template x);
        boolean updateTemplate(String t, Template x, long expectedVersion);
        List<TemplateVersion> versions(String t, String templateId);
        Optional<TemplateVersion> version(String t, String templateId, int versionNo);
        void insertVersion(String t, TemplateVersion v);
        boolean verifyVersion(String t, String templateId, int versionNo, String by, Instant at, String note);
        // offerings
        Optional<Offering> offering(String t, String id);
        Optional<Offering> offeringFor(String t, String templateId, String facilityId);
        List<Offering> offerings(String t, Set<String> facilityScope, String templateId);
        void insertOffering(String t, Offering o, String by);
        boolean updateOffering(String t, Offering o, long expectedVersion);
        int openEnrolmentCount(String t, String offeringId);
        // settings (facility, key -> value), UNSET = absent
        Optional<String> setting(String t, String facilityId, String key);
        java.util.Map<String, String> settings(String t, String facilityId);
        long putSetting(String t, String facilityId, String key, String value, String by, Long expectedVersion);
        // enrolments
        Optional<Enrolment> enrolment(String t, String id, boolean forUpdate);
        Page<Enrolment> enrolments(String t, Set<String> facilityScope, String status, String teamMember, String patientId, String cursor, int limit);
        List<Enrolment> enrolmentsOfPatient(String t, String patientId);
        List<Enrolment> enrolmentsByStatus(String t, Set<String> statuses, int limit);
        void insertEnrolment(String t, Enrolment e);
        boolean updateEnrolment(String t, Enrolment e, long expectedVersion);
        // visits
        List<Visit> visits(String t, String enrolmentId);
        Optional<Visit> visit(String t, String id);
        boolean insertVisitIfAbsent(String t, Visit v);
        boolean updateVisit(String t, Visit v, long expectedVersion);
        List<Visit> visitsToCancel(String t, int limit);
        List<Visit> visitsInStatus(String t, Set<String> statuses, Instant plannedBefore, int limit);
        List<Visit> dueVisits(String t, Set<String> facilityScope, String teamMember, Instant from, Instant to, Set<String> statuses, int limit);
        // checks, refills, reviews
        void insertCheck(String t, CheckResult c);
        List<CheckResult> checks(String t, String enrolmentId);
        List<Refill> refills(String t, String enrolmentId);
        Optional<Refill> refill(String t, String id);
        boolean insertRefillIfAbsent(String t, Refill r);
        boolean updateRefill(String t, Refill r, long expectedVersion);
        List<Refill> refillsDueBefore(String t, LocalDate before, int limit);
        Optional<Review> review(String t, String id);
        List<Review> reviewsOf(String t, String enrolmentId);
        boolean insertReviewIfAbsent(String t, Review r);
        boolean updateReview(String t, Review r, long expectedVersion);
        List<Review> dueReviews(String t, Set<String> facilityScope, String teamMember, int limit);
        // subscriptions
        Optional<Subscription> subscription(String t, String id);
        Optional<Subscription> openSubscriptionOf(String t, String enrolmentId);
        List<Subscription> subscriptionsOfPatient(String t, String patientId);
        Page<Subscription> subscriptions(String t, Set<String> facilityScope, String status, String cursor, int limit);
        List<Subscription> subscriptionsInStatus(String t, Set<String> statuses, int limit);
        void insertSubscription(String t, Subscription s);
        boolean updateSubscription(String t, Subscription s, long expectedVersion);
        // chat
        Optional<ChatLink> chatLink(String t, String enrolmentId);
        void openChat(String t, String enrolmentId, String by, Instant at);
        void closeChat(String t, String enrolmentId, Instant at);
        void insertDisclosure(String t, Disclosure d);
        List<Disclosure> disclosures(String t, String enrolmentId);
        int markDisclosuresViewed(String t, String enrolmentId, String recipientActor, Instant at);
    }

    /** outpatient_clinical scheduling (SchedulingService.bookForCarePlan): every slot, overbooking and visit-type rule applies. */
    public interface Scheduling {
        record Booked(String appointmentId, String status) {}
        Booked book(TenantContext ctx, String facilityId, String patientId, String visitTypeCode, String providerId, Instant startsAt, Instant endsAt, String key);
        /** requested, confirmed, checked_in, no_show, cancelled, rescheduled; empty when gone. */
        Optional<String> status(TenantContext ctx, String appointmentId);
        void cancel(TenantContext ctx, String appointmentId, String reason);
    }

    /** outpatient_clinical follow-ups (origin care_plan). */
    public interface FollowUps {
        String create(TenantContext ctx, String enrolmentId, String patientId, LocalDate due, String reason, String assignedStaff);
    }

    /** patient_access portal link (D421) and patient existence; NOT_FOUND for a foreign patient. */
    public interface Patients {
        void requireLinked(TenantContext ctx, String patientId);
        /** The patient's registration facility; empty when unknown/not visible. */
        Optional<String> facilityOf(TenantContext ctx, String patientId);
    }

    /** revenue_cycle: invoice + mobile-money collection (CarePlanBilling). */
    public interface Billing {
        record Payment(String collectionId, String invoiceId, long amount, String status, String paymentUrl) {}
        String issueInvoice(TenantContext ctx, String patientId, String description, long amountXaf, LocalDate dueDate, String key);
        Optional<String> invoiceStatus(TenantContext ctx, String invoiceId);
        Payment pay(TenantContext ctx, String patientId, String invoiceId, long amount, String provider, String payerPhone, String key);
    }

    /** diagnostics: a released result that belongs to the linked patient. */
    public interface Records {
        boolean releasedOwn(TenantContext ctx, String patientId, String kind, String resultId);
    }

    /** patient_engagement portal messaging, thread scope care_plan. */
    public interface Chat {
        record Message(String id, String direction, String body, String senderActor, String shareKind, String shareRef, Instant sentAt, Instant readAt) {}
        Page<Message> thread(TenantContext ctx, String enrolmentId, String cursor, int limit);
        Message post(TenantContext ctx, String facilityId, String patientId, String enrolmentId, boolean fromPatient, String body, String shareKind, String shareRef);
        void markRead(TenantContext ctx, String enrolmentId, boolean byPatient);
    }

    /** Transactional outbox. */
    public interface Events {
        void publish(TenantContext ctx, String facilityId, String aggregateType, String aggregateId, String eventType, String payloadJson);
    }
}
