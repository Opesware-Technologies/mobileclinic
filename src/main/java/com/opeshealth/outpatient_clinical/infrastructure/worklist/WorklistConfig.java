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

    /**
     * Staff role codes (workforce.staff_employee.staff_role_code) that may receive a reassigned item: the roles {@link WorklistService#authorize} admits, plus
     * the HR code "nurse" (ward nurses sign in with the triage_nurse role in this wave). Cashier, accountant, HR and unclassified "staff" are never eligible:
     * they could not open or complete the item.
     */
    public static final Set<String> ASSIGNEE_ROLE_CODES;
    static {
        var codes = new java.util.HashSet<>(WorklistService.ROLES);
        codes.add("nurse");
        ASSIGNEE_ROLE_CODES = Set.copyOf(codes);
    }

    static WorklistService.Assignees assignees(ObjectProvider<StaffDirectory> staff) {
        return (ctx, actor, facilityId) -> { StaffDirectory dir = staff.getIfAvailable(); return dir != null && assignees(dir).eligible(ctx, actor, facilityId); };
    }

    /** Active staff with a login AND a worklist-eligible clinical role code, bound to (or covering) the item's facility. */
    public static WorklistService.Assignees assignees(StaffDirectory dir) {
        return (ctx, actor, facilityId) -> {
            boolean all = facilityId == null;
            return dir.messageableSubjectInRoles(ctx.tenantId(), actor, all ? Set.of() : Set.of(facilityId), all, ASSIGNEE_ROLE_CODES).isPresent();
        };
    }
}
