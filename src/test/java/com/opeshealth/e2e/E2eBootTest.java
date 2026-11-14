package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

class E2eBootTest extends E2eBase {
    @Autowired ApplicationContext ctx;

    @Test
    void boots() {
        assertThat(ctx.getBeanDefinitionCount()).isGreaterThan(100);
    }
}
