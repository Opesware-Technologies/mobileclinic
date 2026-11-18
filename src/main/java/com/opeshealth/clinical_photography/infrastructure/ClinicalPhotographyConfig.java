package com.opeshealth.clinical_photography.infrastructure;

import com.opeshealth.clinical_photography.application.ClinicalMediaService;
import com.opeshealth.clinical_photography.application.MediaExceptions;
import com.opeshealth.clinical_photography.application.StoragePort;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantScopedTransactions;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Wiring for module 100. No storage adapter is shipped for a real provider: unless a deployment supplies a {@link StoragePort} bean (or sets
 * {@code opes.storage.adapter=mock} for local development) every storage call fails closed with 503.
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ClinicalPhotographyConfig {
    @Bean @ConditionalOnMissingBean(StoragePort.class)
    StoragePort storagePort(@Value("${opes.storage.adapter:none}") String adapter) {
        if ("mock".equalsIgnoreCase(adapter)) return new LocalMockStoragePort();
        return new StoragePort() {
            private MediaExceptions.StorageUnavailable off() { return new MediaExceptions.StorageUnavailable("no object storage is configured"); }
            @Override public SignedUrl signUpload(String key, String contentType, long sizeBytes, Duration ttl) { throw off(); }
            @Override public SignedUrl signDownload(String key, Duration ttl) { throw off(); }
            @Override public java.util.Optional<ObjectInfo> head(String key) { throw off(); }
        };
    }

    @Bean @ConditionalOnMissingBean
    ClinicalMediaService clinicalMediaService(TenantFeatureFlags flags, TenantScopedTransactions tx, JdbcTemplate jdbc, AuditRecorder audit, StoragePort storage,
                                              @Value("${opes.storage.upload-url-ttl-seconds:600}") long up, @Value("${opes.storage.download-url-ttl-seconds:120}") long down) {
        return new ClinicalMediaService(flags, tx, new JdbcMediaStore(jdbc), audit, storage, Duration.ofSeconds(up), Duration.ofSeconds(down));
    }
}
