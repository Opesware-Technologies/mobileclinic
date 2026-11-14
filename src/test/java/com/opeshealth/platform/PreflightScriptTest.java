package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * Runs scripts/preflight-selftest.sh: the pre-deploy check must FAIL on permit-all, on an unknown or half-configured identity
 * provider and on the shipped defaults, and pass on each complete configuration (threat M32/M33). Local files and synthetic values
 * only; skipped where bash or python3 is missing.
 */
class PreflightScriptTest {
    private static boolean has(String... cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            return p.waitFor(20, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    @Test
    void preflightFailsOnEveryInsecureConfigurationAndPassesOnCompleteOnes() throws Exception {
        File script = new File("scripts/preflight-selftest.sh");
        assumeTrue(script.isFile() && has("bash", "--version") && has("python3", "--version"), "bash/python3 not available");
        Process p = new ProcessBuilder("bash", script.getPath()).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(p.waitFor(120, TimeUnit.SECONDS)).isTrue();
        assertThat(out).contains("permit-all-by-override (exit 1)").contains("firebase-membership-complete (exit 0)").contains("exchange-weak-secret (exit 1)").contains("shipped-defaults-fail").contains(", 0 failed");
        assertThat(p.exitValue()).as(out).isZero();
    }
}
