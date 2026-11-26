package com.opeshealth.sandbox.application;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * The clock of a ONE-SHOT synthetic-data process (ClinicalJourneySeeder): it reads the system time until the seeder pins it to the moment of the
 * journey step it replays, so the services stamp each record with a coherent date over the last ~90 days. It exists only in the seeder process
 * (registered by ClinicalSeedConfig when opes.seed.clinical.enabled=true); the running application never has it.
 */
public final class SeedClock extends Clock {
    private volatile Instant pinned;

    public void pin(Instant at) { this.pinned = at; }

    public void release() { this.pinned = null; }

    @Override public ZoneId getZone() { return ZoneOffset.UTC; }

    @Override public Clock withZone(ZoneId zone) { return this; }

    @Override public Instant instant() { Instant p = pinned; return p == null ? Instant.now() : p; }
}
