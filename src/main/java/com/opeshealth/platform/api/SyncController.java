package com.opeshealth.platform.api;

import com.opeshealth.platform.application.SyncService;
import com.opeshealth.platform.application.TenantContextHolder;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/** /api/v1/sync. Registered only when opes.sync.enabled=true (default false). Tenant comes from the verified token. */
@RestController
@RequestMapping("/api/v1/sync")
@ConditionalOnProperty(name = "opes.sync.enabled", havingValue = "true")
public class SyncController {

    public record ChangeDto(String opId, String entity, String recordId, String facilityId, long baseVersion,
                            String action, Map<String, Object> payload) {}

    public record PushRequest(List<ChangeDto> changes) {}

    private final SyncService sync;
    private final JsonMapper mapper;

    public SyncController(SyncService sync, JsonMapper mapper) {
        this.sync = sync;
        this.mapper = mapper;
    }

    /** D292: offline sync moves clinical and financial records both ways, so only staff roles (admin, clinician) may use it; a patient or partner token gets 403. */
    static final java.util.Set<String> SYNC_ROLES = java.util.Set.of("admin", "clinician");

    private static com.opeshealth.platform.domain.TenantContext staff() {
        var ctx = TenantContextHolder.require();
        if (ctx.roles().stream().noneMatch(SYNC_ROLES::contains)) throw new RoleNotPermittedException();
        return ctx;
    }

    @PostMapping("/push")
    public List<SyncService.Result> push(@RequestBody PushRequest req, @org.springframework.web.bind.annotation.RequestHeader(value = "X-Device-Id", required = false) String deviceId) {
        var ctx = staff();   // role first, then the optional device header (absent = the previous behaviour, no device recorded)
        if (deviceId != null && !deviceId.matches("[A-Za-z0-9._:-]{1,128}")) throw new IllegalArgumentException("X-Device-Id must be 1-128 characters of letters, digits . _ : -");
        List<SyncService.Change> changes = req.changes().stream()
                .map(c -> new SyncService.Change(c.opId(), c.entity(), c.recordId(), c.facilityId(), c.baseVersion(),
                        c.action(), mapper.writeValueAsString(c.payload() == null ? Map.of() : c.payload())))
                .toList();
        return sync.push(ctx, changes, deviceId, true);
    }

    @GetMapping("/pull")
    public SyncService.PullPage pull(@RequestParam(defaultValue = "0") long cursor,
                                     @RequestParam(defaultValue = "100") int limit) {
        return sync.pull(staff(), cursor, limit);
    }
}
