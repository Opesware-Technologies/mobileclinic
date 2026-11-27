package com.opeshealth.governance.api;

import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.application.PatientAccessLogService;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Patient portal: "who viewed my record" (role, facility and time only; no staff identities). Role patient, linked to the patient; hidden (404) unless the
 * tenant setting patient_access_log_visible is on (default off). Flag api.patient_access (the portal's flag).
 */
@RestController
@RequestMapping("/api/v1/patient-access/portal/patients")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PatientAccessLogController {
    public record AccessLogItem(String at, String kind, String role, String facilityId, String purposeCode, String resolution) {}
    public record AccessLogPage(List<AccessLogItem> items, String nextCursor) {}

    private final PatientAccessLogService service;
    private final TenantFeatureFlags flags;

    public PatientAccessLogController(PatientAccessLogService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    @GetMapping("/{id}/access-log")
    public ResponseEntity<AccessLogPage> accessLog(@PathVariable String id, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, "api.patient_access")) throw new GovernanceException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        var p = service.accessLog(ctx, id, cursor, limit);
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(new AccessLogPage(p.items().stream()
                .map(i -> new AccessLogItem(i.at().toString(), i.kind(), i.role(), i.facilityId(), i.purposeCode(), i.resolution())).toList(), p.nextCursor()));
    }
}
