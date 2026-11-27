package com.opeshealth.care_plans.infrastructure;

import com.opeshealth.care_plans.application.CarePlanException;
import com.opeshealth.care_plans.application.CarePlanException.Kind;
import com.opeshealth.care_plans.application.CarePlanJob;
import com.opeshealth.care_plans.application.CarePlanModels.Page;
import com.opeshealth.care_plans.application.CarePlanPorts;
import com.opeshealth.care_plans.application.CarePlanPortalService;
import com.opeshealth.care_plans.application.CarePlanService;
import com.opeshealth.diagnostics.application.DiagnosticsPortalService;
import com.opeshealth.outpatient_clinical.application.FollowUpService;
import com.opeshealth.outpatient_clinical.application.flow.SchedulingService;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PortalService;
import com.opeshealth.patient_engagement.application.PortalInboxService;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.BillingPortalService;
import com.opeshealth.revenue_cycle.application.BillingService;
import com.opeshealth.revenue_cycle.application.CarePlanBilling;
import com.opeshealth.revenue_cycle.application.RevenueRepository;
import com.opeshealth.revenue_cycle.application.payments.CollectionService;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wiring of the care_plans module; every adapter uses the other module's PUBLIC application API only. */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class CarePlansConfig {

    @Bean
    CarePlanService carePlanService(TenantFeatureFlags flags, TenantScopedTransactions tx, JdbcTemplate jdbc, SchedulingService scheduling, FollowUpService followUps,
                                    BillingService billing, RevenueRepository revenue, ObjectProvider<CollectionService> collections, BillingPortalService billingPortal,
                                    PortalInboxService inbox, IdempotencyKeys idem, AuditRecorder audit) {
        CarePlanBilling cpBilling = new CarePlanBilling(billing, revenue, collections::getIfAvailable, billingPortal.links());
        return new CarePlanService(flags, tx, new JdbcCarePlanStore(jdbc), scheduling(scheduling), followUps(followUps), billing(cpBilling), chat(inbox), events(jdbc), idem, audit);
    }

    @Bean
    CarePlanPortalService carePlanPortalService(CarePlanService core, PortalService portal, DiagnosticsPortalService diagnostics) {
        return new CarePlanPortalService(core, patients(portal), (ctx, pid, kind, id) -> guard(() -> diagnostics.isReleasedForLinkedPatient(ctx, pid, kind, id)));
    }

    @Bean
    CarePlanJob carePlanJob(CarePlanService core, @Value("${opes.jobs.batch-size:100}") int batch) { return new CarePlanJob(core, batch); }

    static CarePlanPorts.Scheduling scheduling(SchedulingService s) {
        return new CarePlanPorts.Scheduling() {
            @Override public Booked book(TenantContext ctx, String facilityId, String patientId, String visitTypeCode, String providerId, java.time.Instant startsAt, java.time.Instant endsAt, String key) {
                var b = s.bookForCarePlan(ctx, facilityId, patientId, visitTypeCode, providerId, startsAt, endsAt, key);
                return new Booked(b.id(), b.status());
            }
            @Override public Optional<String> status(TenantContext ctx, String appointmentId) { return s.carePlanVisit(ctx, appointmentId).map(SchedulingService.BookedVisit::status); }
            @Override public void cancel(TenantContext ctx, String appointmentId, String reason) { s.cancelForCarePlan(ctx, appointmentId, reason); }
        };
    }

    static CarePlanPorts.FollowUps followUps(FollowUpService f) { return (ctx, e, p, d, r, a) -> guard(() -> f.createForCarePlan(ctx, e, p, d, r, a)); }

    static CarePlanPorts.Billing billing(CarePlanBilling b) {
        return new CarePlanPorts.Billing() {
            @Override public String issueInvoice(TenantContext ctx, String patientId, String description, long amountXaf, java.time.LocalDate dueDate, String key) { return guard(() -> b.issueInvoice(ctx, patientId, description, amountXaf, dueDate, key)); }
            @Override public Optional<String> invoiceStatus(TenantContext ctx, String invoiceId) { return b.invoiceStatus(ctx, invoiceId); }
            @Override public Payment pay(TenantContext ctx, String patientId, String invoiceId, long amount, String provider, String payerPhone, String key) {
                var p = guard(() -> b.pay(ctx, patientId, invoiceId, amount, provider, payerPhone, key));
                return new Payment(p.collectionId(), p.invoiceId(), p.amount(), p.status(), p.paymentUrl());
            }
        };
    }

    static CarePlanPorts.Chat chat(PortalInboxService inbox) {
        return new CarePlanPorts.Chat() {
            private Message m(PortalInboxService.ThreadMessage x) { return new Message(x.id(), x.direction(), x.body(), x.senderActor(), x.shareKind(), x.shareRef(), x.sentAt(), x.readAt()); }
            @Override public Page<Message> thread(TenantContext ctx, String enrolmentId, String cursor, int limit) {
                var p = inbox.carePlanThread(ctx, enrolmentId, cursor, limit);
                return new Page<>(p.items().stream().map(this::m).toList(), p.nextCursor());
            }
            @Override public Message post(TenantContext ctx, String facilityId, String patientId, String enrolmentId, boolean fromPatient, String body, String shareKind, String shareRef) {
                return m(guard(() -> inbox.postCarePlan(ctx, facilityId, patientId, enrolmentId, fromPatient, body, shareKind, shareRef)));
            }
            @Override public void markRead(TenantContext ctx, String enrolmentId, boolean byPatient) { inbox.markCarePlanRead(ctx, enrolmentId, byPatient); }
        };
    }

    static CarePlanPorts.Patients patients(PortalService portal) {
        return new CarePlanPorts.Patients() {
            @Override public void requireLinked(TenantContext ctx, String patientId) {
                try { portal.requireLinkedJoined(ctx, patientId); } catch (PatientAccessException e) { throw translate(e); }
            }
            @Override public Optional<String> facilityOf(TenantContext ctx, String patientId) {
                try { return Optional.ofNullable(portal.registrationFacilityJoined(ctx, patientId)); } catch (PatientAccessException e) { throw translate(e); }
            }
        };
    }

    /** Another module's error (its kind() enum) in this module's vocabulary, so the care-plan problem mapping answers 400/403/404/409, never 500. */
    static RuntimeException foreign(RuntimeException e) {
        if (e instanceof CarePlanException) return e;
        try {
            Object k = e.getClass().getMethod("kind").invoke(e);
            String n = k instanceof Enum<?> en ? en.name() : "";
            Kind kind = switch (n) {
                case "NOT_FOUND" -> Kind.NOT_FOUND;
                case "FORBIDDEN" -> Kind.FORBIDDEN;
                case "FACILITY_FORBIDDEN" -> Kind.FACILITY_FORBIDDEN;
                case "INVALID", "UNPROCESSABLE" -> Kind.INVALID;
                case "IDEMPOTENCY_CONFLICT" -> Kind.IDEMPOTENCY_CONFLICT;
                case "VERSION_CONFLICT" -> Kind.VERSION_CONFLICT;
                default -> Kind.STATE_CONFLICT;
            };
            return new CarePlanException(kind, e.getMessage());
        } catch (ReflectiveOperationException | RuntimeException x) {
            return e;
        }
    }

    interface Call<T> { T get(); }
    static <T> T guard(Call<T> c) { try { return c.get(); } catch (RuntimeException e) { throw foreign(e); } }

    private static CarePlanException translate(PatientAccessException e) {
        return e.kind() == PatientAccessException.Kind.FORBIDDEN ? new CarePlanException(Kind.FORBIDDEN, "role not permitted") : new CarePlanException(Kind.NOT_FOUND, "patient not found");
    }

    static CarePlanPorts.Events events(JdbcTemplate jdbc) {
        return (ctx, facilityId, aggregateType, aggregateId, eventType, payload) ->
                jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                        UUID.randomUUID(), ctx.tenantId(), facilityId, aggregateType, aggregateId, eventType, payload);
    }
}
