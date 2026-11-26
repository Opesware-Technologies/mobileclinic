package com.opeshealth.sandbox.infrastructure;

import com.opeshealth.master_catalogue.application.MasterCatalogueService;
import com.opeshealth.sandbox.application.MasterCatalogueSeeder;
import java.util.Arrays;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * ONE-SHOT master catalogue fill (scripts/seed/run-master-catalogue-seed.sh). Exists ONLY when {@code opes.seed.master-catalogue.enabled=true} (default OFF,
 * never set for the running app): the throw-away container seeds the platform master catalogue, auto-links the listed tenants' items, logs the counts and exits.
 * {@code opes.seed.master-catalogue.dry-run=true} (the default) writes nothing and only prints what would happen.
 */
@Configuration
@ConditionalOnProperty(name = {"opes.seed.master-catalogue.enabled", "opes.api.v1.enabled"}, havingValue = "true")
public class MasterCatalogueSeedConfig {
    private static final Logger LOG = LoggerFactory.getLogger(MasterCatalogueSeedConfig.class);

    @Bean
    ApplicationRunner masterCatalogueSeedRunner(MasterCatalogueService svc, ApplicationContext ctx,
            @Value("${opes.seed.master-catalogue.platform-tenant-id:}") String platformTenant, @Value("${opes.seed.master-catalogue.link-tenant-ids:}") String linkTenants,
            @Value("${opes.seed.master-catalogue.dry-run:true}") boolean dryRun, @Value("${opes.seed.master-catalogue.exit-after:true}") boolean exit) {
        return args -> {
            int code = 0;
            try {
                if (platformTenant.isBlank()) throw new IllegalArgumentException("opes.seed.master-catalogue.platform-tenant-id is required");
                List<String> tenants = Arrays.stream(linkTenants.split(",")).map(String::trim).filter(t -> !t.isEmpty()).toList();
                LOG.info("master catalogue seed: {}", MasterCatalogueSeeder.describe(new MasterCatalogueSeeder(svc).run(platformTenant.trim(), tenants, dryRun)));
            } catch (RuntimeException e) {
                LOG.error("master catalogue seed refused or failed: {}", e.getMessage());
                code = 2;
            }
            if (exit) { final int c = code; System.exit(SpringApplication.exit(ctx, () -> c)); }
        };
    }
}
