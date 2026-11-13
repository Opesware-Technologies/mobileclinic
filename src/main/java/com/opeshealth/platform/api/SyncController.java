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

    @PostMapping("/push")
    public List<SyncService.Result> push(@RequestBody PushRequest req) {
        var ctx = TenantContextHolder.require();
        List<SyncService.Change> changes = req.changes().stream()
                .map(c -> new SyncService.Change(c.opId(), c.entity(), c.recordId(), c.facilityId(), c.baseVersion(),
                        c.action(), mapper.writeValueAsString(c.payload() == null ? Map.of() : c.payload())))
                .toList();
        return sync.push(ctx, changes);
    }

    @GetMapping("/pull")
    public SyncService.PullPage pull(@RequestParam(defaultValue = "0") long cursor,
                                     @RequestParam(defaultValue = "100") int limit) {
        return sync.pull(TenantContextHolder.require(), cursor, limit);
    }
}
