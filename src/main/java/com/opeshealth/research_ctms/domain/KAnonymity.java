package com.opeshealth.research_ctms.domain;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * k-anonymity suppression gate. {@link #generalise} is the port of the TypeScript enforceKAnonymity (equivalence classes over region, age band, sex and diagnosis; classes with fewer than k distinct
 * subjects are generalised to NATIONAL_GENERALIZED / 0-99 / ALL), proved by golden vectors. {@link #enforce} adds what the TypeScript lacked (D136): it declared {@code kAnonymitySatisfied: true} unconditionally even
 * though the generalised records can themselves form a class below k (for example one rare record); after generalising, any record still in a class below k is REMOVED and the satisfied flag is computed from the
 * released records, not asserted.
 */
public final class KAnonymity {
    private KAnonymity() {}

    /** The minimum threshold: the TypeScript names its gate "k >= 5". */
    public static final int MIN_K = 5;
    public static final List<String> QUASI_IDENTIFIERS = List.of("Region", "AgeBand", "Gender", "Diagnosis");

    public record Sample(String equivalenceKey, int count, boolean wasSuppressed) {}

    public record Report(int kThreshold, int totalRecordsEvaluated, int distinctEquivalenceClasses, int smallCellsDetected, int smallCellsSuppressed, boolean kAnonymitySatisfied, List<Sample> smallCellSamples, int recordsRemoved) {}

    /** {@code keptIndexes} are the positions in the INPUT list of the released records (all of them for {@link #generalise}). */
    public record Result(List<Map<String, Object>> records, Report report, List<Integer> keptIndexes) {}

    private record Qi(String region, String ageBand, String gender, String diagnosis, String subject) {
        String key() { return region + "|" + ageBand + "|" + gender + "|" + diagnosis; }
    }

    private static String firstNonNull(String fallback, Object... vals) {
        for (Object v : vals) if (v != null) return String.valueOf(v);
        return fallback;
    }

    @SuppressWarnings("unchecked")
    private static Qi qi(Map<String, Object> rec, int idx) {
        Map<String, Object> ctx = rec.get("clinicalContext") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        return new Qi(
                firstNonNull("NATIONAL_GENERALIZED", rec.get("cohortRegion"), rec.get("patientRegion"), rec.get("reportingRegion"), rec.get("region"), ctx.get("region")),
                firstNonNull("0-99", rec.get("ageBand"), ctx.get("ageBand")),
                firstNonNull("ALL", rec.get("sexAtBirth"), rec.get("gender"), ctx.get("gender")),
                firstNonNull("UNSPECIFIED", rec.get("primaryDiagnosisIcd10"), rec.get("indicationIcd10"), ctx.get("indicationIcd10")),
                firstNonNull("row-" + idx, rec.get("usubjid"), rec.get("pseudonymPatientToken"), rec.get("researchSubjectToken"), rec.get("substanceId"), rec.get("id")));
    }

    private static Map<String, Set<String>> classes(List<Map<String, Object>> records) {
        Map<String, Set<String>> m = new LinkedHashMap<>();
        for (int i = 0; i < records.size(); i++) {
            Qi q = qi(records.get(i), i);
            m.computeIfAbsent(q.key(), k -> new LinkedHashSet<>()).add(q.subject());
        }
        return m;
    }

    /** TypeScript parity: generalise the records of every class below k. Report fields except {@code kAnonymitySatisfied} (always true there) and {@code recordsRemoved} (0) match the TypeScript. */
    public static Result generalise(List<Map<String, Object>> records, int k) {
        if (records.isEmpty()) return new Result(List.of(), new Report(k, 0, 0, 0, 0, true, List.of(), 0), List.of());
        Map<String, Set<String>> classes = classes(records);
        Set<String> small = new LinkedHashSet<>();
        List<Sample> samples = new ArrayList<>();
        classes.forEach((key, subjects) -> {
            if (subjects.size() < k) {
                small.add(key);
                if (samples.size() < 8) samples.add(new Sample(key, subjects.size(), true));
            }
        });
        List<Map<String, Object>> updated = new ArrayList<>();
        for (int i = 0; i < records.size(); i++) {
            Map<String, Object> rec = records.get(i);
            if (!small.contains(qi(rec, i).key())) { updated.add(rec); continue; }
            Map<String, Object> clone = new LinkedHashMap<>(rec);
            if (clone.containsKey("cohortRegion")) clone.put("cohortRegion", "NATIONAL_GENERALIZED");
            if (clone.containsKey("patientRegion")) clone.put("patientRegion", "NATIONAL_GENERALIZED");
            if (clone.containsKey("region")) clone.put("region", "NATIONAL_GENERALIZED");
            if (clone.containsKey("ageBand")) clone.put("ageBand", "0-99");
            if (clone.containsKey("sexAtBirth")) clone.put("sexAtBirth", "ALL");
            if (clone.containsKey("gender")) clone.put("gender", "ALL");
            if (clone.get("clinicalContext") instanceof Map<?, ?> m) {
                @SuppressWarnings("unchecked") Map<String, Object> ctx = new LinkedHashMap<>((Map<String, Object>) m);
                ctx.put("ageBand", "0-99");
                ctx.put("gender", "ALL");
                clone.put("clinicalContext", ctx);
            }
            clone.put("kAnonymitySuppressed", true);
            updated.add(clone);
        }
        return new Result(updated, new Report(k, records.size(), classes.size(), small.size(), small.size(), true, samples, 0), java.util.stream.IntStream.range(0, records.size()).boxed().toList());
    }

    /** Generalise, then remove every record whose class is still below k, and report truthfully. */
    public static Result enforce(List<Map<String, Object>> records, int k) {
        if (k < MIN_K) throw new IllegalArgumentException("kAnonymityThreshold must be at least " + MIN_K);
        Result g = generalise(records, k);
        if (records.isEmpty()) return g;
        Map<String, Set<String>> after = classes(g.records());
        Set<String> stillSmall = new HashSet<>();
        after.forEach((key, subjects) -> { if (subjects.size() < k) stillSmall.add(key); });
        List<Map<String, Object>> kept = new ArrayList<>();
        List<Integer> keptIdx = new ArrayList<>();
        for (int i = 0; i < g.records().size(); i++) {
            if (!stillSmall.contains(qi(g.records().get(i), i).key())) { kept.add(g.records().get(i)); keptIdx.add(i); }
        }
        boolean satisfied = classes(kept).values().stream().allMatch(s -> s.size() >= k);
        Report r = g.report();
        return new Result(kept, new Report(k, r.totalRecordsEvaluated(), r.distinctEquivalenceClasses(), r.smallCellsDetected(), r.smallCellsSuppressed(), satisfied, r.smallCellSamples(), g.records().size() - kept.size()), keptIdx);
    }
}
