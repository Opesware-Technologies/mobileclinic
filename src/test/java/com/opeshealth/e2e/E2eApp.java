package com.opeshealth.e2e;

import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.FullyQualifiedAnnotationBeanNameGenerator;

/**
 * The production module set (every {@code com.opeshealth.<module>} package) without the legacy H2-era {@code mobileclinic} scaffolding, whose JPA
 * tables are created by Hibernate DDL and therefore cannot exist for the non-owner application role on PostgreSQL (see docs/BLOCKERS.md, E2E-1).
 */
@Configuration
@EnableAutoConfiguration
@ComponentScan(basePackages = "com.opeshealth", nameGenerator = FullyQualifiedAnnotationBeanNameGenerator.class,
        excludeFilters = {
            @ComponentScan.Filter(type = FilterType.REGEX, pattern = "com\\.opeshealth\\.mobileclinic\\..*"),
            @ComponentScan.Filter(type = FilterType.REGEX, pattern = "com\\.opeshealth\\.e2e\\..*"),
            @ComponentScan.Filter(type = FilterType.REGEX, pattern = ".*Test.*"),
            @ComponentScan.Filter(type = FilterType.REGEX, pattern = "com\\.opeshealth\\.OpesHealthPlatformApplication")})
class E2eApp {}
