package com.opeshealth.analytics_ai.domain;

import java.util.List;

/**
 * Module 82 population read model rules (verification required, from memory: CMS cell size suppression policy; HIPAA Privacy Rule 45 CFR 164.514(b)). Pure: suppression is applied to counts the
 * read model returns, with a minimum cell size and an age band width supplied by the clinic on every call. Complementary (secondary) suppression is NOT performed: the output is meant for
 * internal management reporting, and the register says so.
 */
public final class Population {
    private Population() {}

    /** One cell: facility x gender x age band. {@code count} is null when {@code suppressed}. */
    public record Cell(String facilityId, String gender, int bandStartYears, int bandWidthYears, Integer count, boolean suppressed) {}

    public record Registrations(int bandWidthYears, int minCellSize, List<Cell> cells) {}

    public record RawCell(String facilityId, String gender, int bandStartYears, long count) {}

    /** Applies the minimum cell size: a count below it becomes suppressed with no number. Zero cells never appear. */
    public static Cell apply(RawCell c, int bandWidthYears, int minCellSize) {
        Integer n = suppressed(c.count(), minCellSize);
        return new Cell(c.facilityId(), c.gender(), c.bandStartYears(), bandWidthYears, n, n == null);
    }

    /** The one small-cell rule: a count below the minimum cell size is returned as null (suppressed). */
    public static Integer suppressed(long count, int minCellSize) {
        return count < minCellSize ? null : (int) count;
    }

    /** Coverage cluster (TS getCoverageClusters): patients per region / health district / village. No coordinates, diagnoses or identifiers. */
    public record RawCluster(String region, String healthDistrict, String village, long patients) {}

    public record Cluster(String region, String healthDistrict, String village, Integer patientCount, boolean suppressed) {}

    public record Coverage(int minCellSize, List<Cluster> clusters) {}

    public static Cluster apply(RawCluster c, int minCellSize) {
        Integer n = suppressed(c.patients(), minCellSize);
        return new Cluster(c.region(), c.healthDistrict(), c.village(), n, n == null);
    }

    /** Clinic reporting configuration; {@code minCellSize} null = never set (version 0). */
    public record ReportingConfig(Integer minCellSize, long version) {}
}
