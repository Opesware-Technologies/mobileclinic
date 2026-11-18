package com.opeshealth.platform.api;

import com.opeshealth.platform.application.SyncRecoveryService;
import com.opeshealth.platform.application.TenantContextHolder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Admin-only recovery of rejected sync operations and per-device operation listing. Product 'platform'. Registered only when opes.sync.enabled=true. */
@RestController
@RequestMapping("/api/v1/platform")
@ConditionalOnProperty(name = "opes.sync.enabled", havingValue = "true")
public class SyncRecoveryController {
    public record HandleRequest(String note) {}

    private final SyncRecoveryService service;

    public SyncRecoveryController(SyncRecoveryService service) { this.service = service; }

    @GetMapping("/sync-recovery/operations")
    public SyncRecoveryService.OpPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String entity, @RequestParam(required = false) String deviceId,
                                           @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.list(TenantContextHolder.require(), status, entity, deviceId, cursor, limit);
    }

    @GetMapping("/sync-recovery/operations/{id}")
    public ResponseEntity<SyncRecoveryService.Op> get(@PathVariable String id) {
        var o = service.get(TenantContextHolder.require(), id);
        return ResponseEntity.ok().eTag(SyncRecoveryService.etag(o)).body(o);
    }

    @PostMapping("/sync-recovery/operations/{id}/retry")
    public ResponseEntity<SyncRecoveryService.Op> retry(@PathVariable String id, @RequestBody(required = false) HandleRequest in,
            @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var o = service.retry(TenantContextHolder.require(), id, ifMatch, key, in == null ? null : in.note());
        return ResponseEntity.ok().eTag(SyncRecoveryService.etag(o)).body(o);
    }

    @PostMapping("/sync-recovery/operations/{id}/discard")
    public ResponseEntity<SyncRecoveryService.Op> discard(@PathVariable String id, @RequestBody(required = false) HandleRequest in,
            @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var o = service.discard(TenantContextHolder.require(), id, ifMatch, key, in == null ? null : in.note());
        return ResponseEntity.ok().eTag(SyncRecoveryService.etag(o)).body(o);
    }

    @GetMapping("/sync/devices")
    public SyncRecoveryService.DevicePage devices(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.devices(TenantContextHolder.require(), cursor, limit);
    }

    @GetMapping("/sync/devices/{deviceId}/operations")
    public SyncRecoveryService.DeviceOpPage deviceOperations(@PathVariable String deviceId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.deviceOperations(TenantContextHolder.require(), deviceId, cursor, limit);
    }
}
