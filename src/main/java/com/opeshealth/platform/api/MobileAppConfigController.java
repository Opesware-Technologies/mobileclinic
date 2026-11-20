package com.opeshealth.platform.api;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * PUBLIC (unauthenticated, SecurityConfig {@link #PATH}) mobile app configuration read before sign-in: the minimum supported and latest app versions and an
 * optional maintenance message. Pure configuration: no tenant, no user, no PHI, no database. Like the public document check, it is outside the tenant API
 * spec (openapi/opes-v1.json has no public operation). Cached briefly by clients.
 */
@RestController
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MobileAppConfigController {
    public static final String PATH = "/api/v1/platform/app-config/mobile";
    static final String VERSION = "^\\d{1,4}(\\.\\d{1,4}){0,2}$";

    public record AppConfig(String minVersion, String latestVersion, boolean maintenance, Map<String, String> maintenanceMessage, String storeUrlIos, String storeUrlAndroid) {}

    private final AppConfig config;

    public MobileAppConfigController(@Value("${opes.mobile.app.min-version:1.0.0}") String min, @Value("${opes.mobile.app.latest-version:1.0.0}") String latest,
            @Value("${opes.mobile.app.maintenance:false}") boolean maintenance, @Value("${opes.mobile.app.maintenance-message-en:}") String msgEn,
            @Value("${opes.mobile.app.maintenance-message-fr:}") String msgFr, @Value("${opes.mobile.app.store-url-ios:}") String ios,
            @Value("${opes.mobile.app.store-url-android:}") String android) {
        if (!min.matches(VERSION) || !latest.matches(VERSION)) throw new IllegalStateException("opes.mobile.app.min-version / latest-version must be dotted numbers");
        this.config = new AppConfig(min, latest, maintenance, Map.of("en", msgEn, "fr", msgFr), ios.isBlank() ? null : ios, android.isBlank() ? null : android);
    }

    @GetMapping(path = PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AppConfig> get() {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(java.time.Duration.ofMinutes(5)).cachePublic()).body(config);
    }
}
