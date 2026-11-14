package com.opeshealth.platform.api;

import com.opeshealth.platform.application.ApiKeyAdminService;
import com.opeshealth.platform.application.ApiKeyException;
import com.opeshealth.platform.application.ApiKeyException.Kind;
import com.opeshealth.platform.application.ApiKeyModels.UsagePage;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** A tenant admin's read-only view of its OWN tenant's API usage, aggregated per day, key and product. Counts only: no payloads, no PII. */
@RestController
@RequestMapping("/api/v1/platform/api-usage")
@ConditionalOnProperty(name = "opes.api-keys.enabled", havingValue = "true")
public class ApiUsageController {
    private final ApiKeyAdminService service;
    private final TenantFeatureFlags flags;

    public ApiUsageController(ApiKeyAdminService service, TenantFeatureFlags flags) {
        this.service = service;
        this.flags = flags;
    }

    private static LocalDate date(String v, String what) {
        if (v == null || v.isBlank()) return null;
        try { return LocalDate.parse(v); } catch (DateTimeParseException e) { throw new ApiKeyException(Kind.INVALID, "invalid " + what + " (yyyy-MM-dd)"); }
    }

    @GetMapping
    public UsagePage usage(@RequestParam(required = false) String from, @RequestParam(required = false) String to, @RequestParam(required = false) String product,
                           @RequestParam(required = false) String keyId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "100") int limit) {
        var ctx = ApiKeysController.gate(flags);
        try {
            return service.usage(ctx, date(from, "from"), date(to, "to"), product, keyId, cursor, ApiKeysController.bounded(limit));
        } catch (IllegalArgumentException | DateTimeParseException e) {
            throw new ApiKeyException(Kind.INVALID, "invalid cursor");
        }
    }
}
