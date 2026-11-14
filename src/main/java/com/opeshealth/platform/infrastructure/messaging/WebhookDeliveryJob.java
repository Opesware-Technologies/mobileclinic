package com.opeshealth.platform.infrastructure.messaging;

import com.opeshealth.platform.application.WebhookDispatcher;
import com.opeshealth.platform.application.WebhookPorts.TenantDirectory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Scheduled shell around {@link WebhookDispatcher}; only created when {@code opes.jobs.webhooks.enabled=true}. One tenant's failure never stops the others. */
public class WebhookDeliveryJob {
    private static final Logger LOG = LoggerFactory.getLogger(WebhookDeliveryJob.class);
    private final WebhookDispatcher dispatcher;
    private final TenantDirectory tenants;

    public WebhookDeliveryJob(WebhookDispatcher dispatcher, TenantDirectory tenants) {
        this.dispatcher = dispatcher;
        this.tenants = tenants;
    }

    @Scheduled(fixedDelayString = "${opes.jobs.webhooks.interval-ms:15000}")
    public void run() {
        for (String tenantId : tenants.tenantIds()) {
            try {
                dispatcher.runOnce(WebhookDispatcher.workerContext(tenantId));
            } catch (RuntimeException e) {
                LOG.warn("webhook run failed for a tenant: {}", e.getClass().getSimpleName());
            }
        }
    }
}
