package com.opeshealth.outpatient_clinical.infrastructure.mobile;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerService;
import com.opeshealth.outpatient_clinical.application.mobile.ResultLoopService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantJob;
import com.opeshealth.platform.application.push.StaffNotificationService;
import com.opeshealth.platform.domain.TenantContext;
import org.springframework.beans.factory.annotation.Value;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wires the mobile practitioner dashboard and result acknowledgement (flag api.mobile_practitioner). */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PractitionerConfig {
    @Bean
    PractitionerService practitionerService(TenantScopedTransactions tx, JdbcTemplate jdbc, OutpatientEvents events, IdempotencyKeys idem, AuditRecorder audit, Clock clock,
                                            org.springframework.beans.factory.ObjectProvider<com.opeshealth.outpatient_clinical.application.worklist.WorklistService> worklist,
                                            com.opeshealth.platform.application.access.ClinicalAccessPolicy access) {
        return new PractitionerService(tx, new JdbcPractitionerReadModel(jdbc), events, idem, audit, clock).withWorklist(worklist.getIfAvailable()).withClinicalAccess(access);
    }

    @Bean
    ResultLoopService resultLoopService(TenantScopedTransactions tx, JdbcTemplate jdbc, PractitionerService practitioner, OutpatientEvents events, IdempotencyKeys idem,
                                        AuditRecorder audit, StaffNotificationService feed, Clock clock) {
        return new ResultLoopService(tx, new JdbcPractitionerReadModel(jdbc), practitioner, events, idem, audit, alerts(feed), clock);
    }

    /** Staff notifications through the platform feed (generic key + lab order id; the app fetches details itself). */
    public static ResultLoopService.StaffAlerts alerts(StaffNotificationService feed) {
        return (ctx, recipient, facilityId, key, labOrderId) -> feed.publish(ctx, recipient, facilityId, "result", key, "lab_order", labOrderId);
    }

    /** Routing to covers + escalation of unacknowledged critical results; only when background jobs are on and the tenant has api.mobile_practitioner. */
    @Bean @ConditionalOnProperty(name = "opes.jobs.enabled", havingValue = "true")
    TenantJob resultRoutingJob(ResultLoopService loop, TenantFeatureFlags flags, @Value("${opes.jobs.batch-size:100}") int batch) {
        return new TenantJob() {
            @Override public String name() { return "outpatient_clinical.result_routing"; }
            @Override public int run(TenantContext ctx) { return flags.isEnabled(ctx, "api.mobile_practitioner") ? loop.route(ctx, batch) : 0; }
        };
    }
}
