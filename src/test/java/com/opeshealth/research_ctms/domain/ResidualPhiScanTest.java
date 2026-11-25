package com.opeshealth.research_ctms.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The residual identifier scan over a serialized payload: system ids and pseudonyms are not PHI, real identifiers still are. */
class ResidualPhiScanTest {
    private static final String TOKEN = "PT-SH-" + "A1".repeat(28) + "61234567";   // hex64 ending in a phone-shaped digit run

    private static long scan(String payload) { return ExportJobs.residualPhiHits(List.of(Map.of("bundle", payload)), Set.of("PTREF-SYN-000")); }

    @Test
    void randomJobIdsAndPseudonymsEmbeddedInABundleAreNotIdentifiers() {
        // job ids that failed CategoryExportEnginePgTest intermittently (PHONE matched "276301079" and "23021-2372")
        for (String id : new String[] {"4538d0b2-8172-4931-ad46-804276301079", "b9023021-2372-44ed-bb72-1a1c26fe04cb", "c9162385-1026-4fe0-9ef1-eac9a228a28a"})
            assertThat(scan("{\"resourceType\":\"Bundle\",\"id\":\"" + id + "\",\"entry\":[{\"subject\":{\"reference\":\"Patient/" + TOKEN + "\"}}]}")).isZero();
    }

    @Test
    void identifiersInTheSameBundleAreStillCaught() {
        String base = "{\"id\":\"4538d0b2-8172-4931-ad46-804276301079\",\"ref\":\"Patient/" + TOKEN + "\",\"x\":\"";
        assertThat(scan(base + "call 699000101\"}")).isPositive();
        assertThat(scan(base + "born 1990-03-01\"}")).isPositive();
        assertThat(scan(base + "ptref-syn-000\"}")).isPositive();
        assertThat(scan(base + "INS-CMR-SYN1\"}")).isPositive();
    }
}
