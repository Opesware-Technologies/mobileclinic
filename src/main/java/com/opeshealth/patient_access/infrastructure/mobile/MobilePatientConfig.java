package com.opeshealth.patient_access.infrastructure.mobile;

import com.opeshealth.patient_access.application.PatientRepository;
import com.opeshealth.patient_access.application.mobile.PatientBannerService;
import com.opeshealth.patient_access.application.mobile.WristbandDischargeJob;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.OutboxReader;
import com.opeshealth.platform.application.PatientReadAudit;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.ratelimit.RateLimiter;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Wires the mobile practitioner patient banner and QR wristbands (flag api.mobile_practitioner). Operational knobs (not clinical values):
 * {@code opes.mobile.lookup-rate.per-minute} (patient lookups per user per minute, default 30), {@code opes.mobile.wristband-ttl-hours} (lifetime of a
 * new wristband code; default 720 = 30 days, 0 = no expiry; owner decision), {@code opes.mobile.wristband-discharge-lookback-seconds}.
 */
@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MobilePatientConfig {
    @Bean
    PatientBannerService patientBannerService(TenantScopedTransactions tx, JdbcTemplate jdbc, PatientRepository patients, IdempotencyKeys idem, AuditRecorder audit, Clock clock,
                                              ObjectProvider<PatientReadAudit> reads,
                                              @Value("${opes.mobile.lookup-rate.per-minute:30}") int lookupsPerMinute,
                                              @Value("${opes.mobile.wristband-ttl-hours:720}") long ttlHours) {
        return new PatientBannerService(tx, patients, new JdbcWristbandRepository(jdbc), new OutboxPatientEvents(jdbc), idem, audit, clock).withPrecautions(new JdbcPrecautionRepository(jdbc))
                .withBirthDates((t, id) -> jdbc.query("select date_of_birth from patient_access.patient where tenant_id = ? and id = ?", (rs, i) -> rs.getObject(1, java.time.LocalDate.class), t, id)
                        .stream().filter(java.util.Objects::nonNull).findFirst())
                .withReadAudit(reads.getIfAvailable(() -> PatientReadAudit.NONE))
                .withLookupLimiter(new RateLimiter("patient_lookup", RateLimiter.Config.of(Math.max(1, lookupsPerMinute), 60), clock))
                .withWristbandTtl(Duration.ofHours(Math.max(0, ttlHours)))
                .withEmergencyContacts(new JdbcEmergencyContactRepository(jdbc));
    }

    /**
     * OPES Health Network port. {@code opes.health-network.enabled} (default false), {@code .base-url}, {@code .client-id}; the client secret comes from the
     * environment only (OPES_HEALTH_NETWORK_CLIENT_SECRET). The network contract is not published yet (docs/HEALTH_NETWORK.md), so even when enabled this
     * stays the disabled adapter and logs a warning until the real adapter is written.
     */
    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean(com.opeshealth.patient_access.application.network.HealthNetworkPort.class)
    com.opeshealth.patient_access.application.network.HealthNetworkPort healthNetworkPort(@Value("${opes.health-network.enabled:false}") boolean enabled,
                                                                                         @Value("${opes.health-network.base-url:}") String baseUrl) {
        if (enabled) {
            org.slf4j.LoggerFactory.getLogger(MobilePatientConfig.class).warn("opes.health-network.enabled is true but no OPES Health Network adapter is implemented yet "
                    + "(contract pending, docs/HEALTH_NETWORK.md); network lookups answer network_not_configured. base-url set: {}", !baseUrl.isBlank());
        }
        return new com.opeshealth.patient_access.application.network.DisabledHealthNetworkAdapter();
    }

    /**
     * NFC health ID tags (flag api.mobile_practitioner). {@code opes.nfc.tag-key} (env OPES_NFC_TAG_KEY, 32+ bytes; blank = feature answers 404 "not configured"),
     * {@code opes.nfc.key-id} (default k1), {@code opes.nfc.retired-keys} (env OPES_NFC_RETIRED_KEYS, keyId:secret pairs still accepted on resolve),
     * {@code opes.nfc.uri-base} (https base of the NDEF URI record), {@code opes.nfc.tag-ttl-days} (0 = no expiry), {@code opes.nfc.resolve-rate.per-minute} (default 30).
     */
    @Bean
    com.opeshealth.patient_access.application.mobile.HealthIdTagService healthIdTagService(TenantScopedTransactions tx, JdbcTemplate jdbc, PatientRepository patients, PatientBannerService banners,
            IdempotencyKeys idem, AuditRecorder audit, Clock clock, com.opeshealth.patient_access.application.network.HealthNetworkPort network,
            @Value("${opes.nfc.enabled:false}") boolean enabled,
            @Value("${opes.nfc.tag-key:}") String tagKey, @Value("${opes.nfc.key-id:k1}") String keyId, @Value("${opes.nfc.retired-keys:}") String retired,
            @Value("${opes.nfc.uri-base:}") String uriBase, @Value("${opes.nfc.tag-ttl-days:0}") long ttlDays, @Value("${opes.nfc.resolve-rate.per-minute:30}") int perMinute) {
        var codec = enabled ? com.opeshealth.patient_access.application.mobile.HealthIdTagCodec.of(keyId, tagKey, retired)
                : com.opeshealth.patient_access.application.mobile.HealthIdTagCodec.unconfigured();
        return new com.opeshealth.patient_access.application.mobile.HealthIdTagService(tx, patients, new JdbcHealthIdTagRepository(jdbc), banners, codec, idem, audit,
                new OutboxPatientEvents(jdbc), clock)
                .withNetwork(network).withUriBase(uriBase).withTtl(Duration.ofDays(Math.max(0, ttlDays)))
                .withResolveLimiter(new RateLimiter("nfc_resolve", RateLimiter.Config.of(Math.max(1, perMinute), 60), clock));
    }

    @Bean
    WristbandDischargeJob wristbandDischargeJob(TenantScopedTransactions tx, JdbcTemplate jdbc, ObjectProvider<OutboxReader> outbox, PatientBannerService service, TenantFeatureFlags flags, Clock clock,
                                                @Value("${opes.jobs.batch-size:100}") int batch, @Value("${opes.mobile.wristband-discharge-lookback-seconds:300}") long lookback) {
        OutboxReader reader = outbox.getIfAvailable(() -> new com.opeshealth.platform.infrastructure.persistence.JdbcOutboxReader(tx, jdbc));
        return new WristbandDischargeJob(tx, reader, new JdbcWristbandDischargeCursor(jdbc), service, flags, batch, lookback, clock);
    }

    @Bean
    com.opeshealth.patient_access.application.mobile.PatientDetailsService patientDetailsService(TenantScopedTransactions tx, JdbcTemplate jdbc, com.opeshealth.patient_access.application.PatientService service,
            PatientRepository patients, IdempotencyKeys idem, AuditRecorder audit, Clock clock, com.opeshealth.patient_access.application.PortalService portal) {
        return new com.opeshealth.patient_access.application.mobile.PatientDetailsService(tx, service, patients, new JdbcEmergencyContactRepository(jdbc), new OutboxPatientEvents(jdbc), idem, audit, clock)
                .withPortal(portal);
    }
}
