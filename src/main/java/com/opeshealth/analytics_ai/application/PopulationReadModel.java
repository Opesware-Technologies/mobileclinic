package com.opeshealth.analytics_ai.application;

import com.opeshealth.analytics_ai.domain.Population.RawCell;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/** Read-only port: unsuppressed registration counts per facility, gender and age band over a registration period. RLS comes from the surrounding tenant transaction. */
public interface PopulationReadModel {
    List<RawCell> registrationCounts(String tenant, Set<String> facilities, Instant from, Instant to, int bandWidthYears);
}
