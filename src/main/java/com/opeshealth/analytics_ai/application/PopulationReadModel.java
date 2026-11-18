package com.opeshealth.analytics_ai.application;

import com.opeshealth.analytics_ai.domain.Population.RawCell;
import com.opeshealth.analytics_ai.domain.Population.RawCluster;
import com.opeshealth.analytics_ai.domain.Population.ReportingConfig;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/** Read-only port: unsuppressed registration counts per facility, gender and age band over a registration period. RLS comes from the surrounding tenant transaction. */
public interface PopulationReadModel {
    List<RawCell> registrationCounts(String tenant, Set<String> facilities, Instant from, Instant to, int bandWidthYears);

    /** Unsuppressed patient counts per region, health district and village (archived excluded). */
    List<RawCluster> coverageCounts(String tenant, Set<String> facilities, Instant from, Instant to);

    /** Current reporting configuration; version 0 and null size when never set. */
    ReportingConfig config(String tenant);

    /** Optimistic write: true when the stored version equalled {@code expectedVersion} (0 = insert). */
    boolean saveConfig(String tenant, int minCellSize, long expectedVersion, String actor);
}
