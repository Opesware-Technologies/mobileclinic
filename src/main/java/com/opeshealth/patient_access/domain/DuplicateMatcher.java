package com.opeshealth.patient_access.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * Patient identity match, ported EXACTLY from the only matching rule in the TypeScript: the "already known locally?" test in
 * offlineSqlEngine.importMpiPatientToLocal: {@code (p.nationalHealthId && p.nationalHealthId === mpi.ins) || p.phone === mpi.phone}.
 * Exact string equality, no normalisation, no scoring, no thresholds (none exist in the TypeScript and none are invented).
 * Deliberate difference (recorded defect fix, D180): the TypeScript matches two EMPTY phones; here a blank phone never matches.
 * Golden parity: src/test/resources/golden/mpi-duplicate-vectors.json, produced by the real TypeScript.
 */
public final class DuplicateMatcher {
    public static final String NATIONAL_HEALTH_ID = "nationalHealthId";
    public static final String PHONE = "phone";

    private DuplicateMatcher() {}

    /** The matched fields, in a fixed order; empty when the two records are not duplicates. */
    public static List<String> matchedFields(String nhidA, String phoneA, String nhidB, String phoneB) {
        List<String> out = new ArrayList<>(2);
        if (nhidA != null && !nhidA.isEmpty() && nhidA.equals(nhidB)) out.add(NATIONAL_HEALTH_ID);
        if (phoneA != null && !phoneA.isBlank() && phoneA.equals(phoneB)) out.add(PHONE);
        return out;
    }

    public static boolean matches(String nhidA, String phoneA, String nhidB, String phoneB) {
        return !matchedFields(nhidA, phoneA, nhidB, phoneB).isEmpty();
    }
}
