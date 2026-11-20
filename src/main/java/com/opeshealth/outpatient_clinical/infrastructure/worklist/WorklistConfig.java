package com.opeshealth.outpatient_clinical.infrastructure.worklist;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerService;
import com.opeshealth.outpatient_clinical.application.worklist.WorklistService;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.workforce.application.StaffDirectory;
import java.time.Clock;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Wires the per-person worklist (flag api.outpatient_clinical). Reassignment targets come from the workforce directory (fails closed when absent). */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class WorklistConfig {
    @Bean
    WorklistService worklistService(TenantScopedTransactions tx, JdbcTemplate jdbc, OutpatientEvents events, IdempotencyKeys idem, AuditRecorder audit, Clock clock,
                                    ObjectProvider<StaffDirectory> staff, ObjectProvider<PractitionerService> practitioner) {
        return new WorklistService(tx, new JdbcWorklistRepository(jdbc), events, idem, audit, clock)
                .withAssignees(assignees(staff))
                .withResultEntitlement((ctx, id, actor) -> { var p = practitioner.getIfAvailable(); return p != null && p.entitled(ctx, id, actor); });
    }

    /** Active staff with a login, bound to (or covering) the item's facility. */
    static WorklistService.Assignees assignees(ObjectProvider<StaffDirectory> staff) {
        return (ctx, actor, facilityId) -> {
            StaffDirectory dir = staff.getIfAvailable();
            if (dir == null) return false;
            boolean all = facilityId == null;
            return dir.messageableSubject(ctx.tenantId(), actor, all ? Set.of() : Set.of(facilityId), all).isPresent();
        };
    }
}
