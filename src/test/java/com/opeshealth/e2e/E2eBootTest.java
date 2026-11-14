package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.OpesHealthPlatformApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.FullyQualifiedAnnotationBeanNameGenerator;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** The whole module set boots against PostgreSQL as the app role with the REST API ON: no bean-name clash, no ambiguous route. */
class E2eBootTest extends E2eBase {
    @Autowired ApplicationContext ctx;
    @Autowired @org.springframework.beans.factory.annotation.Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;

    @Test
    void boots() {
        assertThat(ctx.getBeanDefinitionCount()).isGreaterThan(100);
        assertThat(mappings.getHandlerMethods().keySet().stream().filter(i -> i.toString().contains("/api/v1/")).count()).isGreaterThan(150);
    }

    /** Ten modules each have a MigrationController: the production application class must scan with fully-qualified names or it fails to start with opes.api.v1.enabled=true. */
    @Test
    void productionApplicationUsesFullyQualifiedBeanNames() {
        assertThat(OpesHealthPlatformApplication.class.getAnnotation(SpringBootApplication.class).nameGenerator()).isEqualTo(FullyQualifiedAnnotationBeanNameGenerator.class);
    }
}
