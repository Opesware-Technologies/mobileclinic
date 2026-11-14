package com.opeshealth.control_plane;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.control_plane.domain.ControlPlane.Metrics;
import com.opeshealth.control_plane.domain.ControlPlane.SubscriptionFacts;
import com.opeshealth.control_plane.domain.ControlPlane.SubscriptionStatus;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** PARITY with TypeScript getPlatformMetrics: vectors come from the real method (src/db/__tests__/platformMetricsGolden.test.ts). */
class PlatformMetricsParityTest {
    private static JsonNode golden;

    @BeforeAll
    static void load() throws Exception {
        try (InputStream in = PlatformMetricsParityTest.class.getResourceAsStream("/golden/platform-metrics-vectors.json")) {
            assertThat(in).isNotNull();
            golden = JsonMapper.builder().build().readTree(in);
        }
    }

    private static List<SubscriptionFacts> facts(JsonNode rows) {
        List<SubscriptionFacts> out = new ArrayList<>();
        for (JsonNode r : rows) out.add(new SubscriptionFacts(SubscriptionStatus.fromDb(r.get("status").asString()), r.get("bedCapacity").asInt(), r.get("monthlyFeeXaf").asLong()));
        return out;
    }

    @Test
    void everyMetricMatchesTypeScriptExactly() {
        assertThat(golden.get("count").asInt()).isEqualTo(300);
        List<String> bad = new ArrayList<>();
        long nonZero = 0;
        for (JsonNode v : golden.get("vectors")) {
            Metrics m = Metrics.of(facts(v.get("in")));
            JsonNode o = v.get("out");
            if (m.totalHospitals() != o.get("totalHospitals").asLong() || m.activeHospitals() != o.get("activeHospitals").asLong() || m.trialHospitals() != o.get("trialHospitals").asLong()
                    || m.pastDueHospitals() != o.get("pastDueHospitals").asLong() || m.totalBeds() != o.get("totalBeds").asLong() || m.totalMrrXaf() != o.get("totalMrrXaf").asLong())
                bad.add(v.get("in").toString());
            if (m.totalMrrXaf() > 0 && m.pastDueHospitals() > 0 && m.trialHospitals() > 0) nonZero++;
        }
        assertThat(bad).isEmpty();
        assertThat(nonZero).as("the vectors exercise every status and fees").isGreaterThan(100);
    }

    /** Mutation check: if Java dropped suspended tenants from the fee total (a plausible "improvement") the vectors must catch it. */
    @Test
    void aMutatedRuleIsCaughtByTheVectors() {
        long caught = 0;
        for (JsonNode v : golden.get("vectors")) {
            long mutated = facts(v.get("in")).stream().filter(f -> f.status() == SubscriptionStatus.ACTIVE).mapToLong(SubscriptionFacts::monthlyFeeXaf).sum();
            if (mutated != v.get("out").get("totalMrrXaf").asLong()) caught++;
        }
        assertThat(caught).isGreaterThan(100);
    }
}
