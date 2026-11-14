package com.opeshealth.ops;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.platform.application.TenantJob;
import com.opeshealth.platform.application.TenantJobRunner;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.PlatformJobsConfig;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** D274: the job scheduler is a SmartLifecycle stopped first on shutdown; after stop no tick runs work and an in-flight pass ends at the next tenant boundary. */
class JobShutdownTest {
    private static PlatformJobsConfig.TenantJobScheduler scheduler(TenantJobRunner runner) throws Exception {
        Constructor<PlatformJobsConfig.TenantJobScheduler> c = PlatformJobsConfig.TenantJobScheduler.class.getDeclaredConstructor(TenantJobRunner.class);
        c.setAccessible(true);
        return c.newInstance(runner);
    }

    @Test
    void stopIsFirstAndHaltsWork() throws Exception {
        List<String> seen = new ArrayList<>();
        TenantJobRunner[] holder = new TenantJobRunner[1];
        PlatformJobsConfig.TenantJobScheduler[] sch = new PlatformJobsConfig.TenantJobScheduler[1];
        TenantJob job = new TenantJob() {
            @Override public String name() { return "test.job"; }
            @Override public int run(TenantContext ctx) {
                seen.add(ctx.tenantId());
                if (ctx.tenantId().equals("t2")) sch[0].stop();   // shutdown arrives while t2 is processed
                return 1;
            }
        };
        holder[0] = new TenantJobRunner(() -> List.of("t1", "t2", "t3", "t4"), List.of(job));
        sch[0] = scheduler(holder[0]);
        assertThat(sch[0].getPhase()).isEqualTo(Integer.MAX_VALUE);
        sch[0].tick();
        assertThat(seen).isEmpty();                    // not started yet: no work before the context is running
        sch[0].start();
        assertThat(sch[0].isRunning()).isTrue();
        sch[0].tick();
        assertThat(seen).containsExactly("t1", "t2");   // the pass ended at the tenant boundary after stop
        assertThat(sch[0].isRunning()).isFalse();
        sch[0].tick();
        assertThat(seen).containsExactly("t1", "t2");   // stopped: later ticks do nothing
    }
}
