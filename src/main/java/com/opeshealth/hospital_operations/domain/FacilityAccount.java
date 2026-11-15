package com.opeshealth.hospital_operations.domain;

import java.time.Instant;
import java.util.Set;

/**
 * The tenant's facility account profile (D591), the port of the TypeScript {@code FacilityAccountProfile}. One per tenant. Vocabularies are the TypeScript unions;
 * no rule beyond the TypeScript shape is added (lengths and non-negative counts are storage limits, not business rules).
 */
public final class FacilityAccount {
    private FacilityAccount() {}

    public static final Set<String> CATEGORIES = Set.of("District Hospital", "Sub-Divisional Hospital (CMA)", "Integrated Health Centre (CSI)", "Mobile Outreach Van");
    public static final Set<String> ONBOARDING = Set.of("completed", "in_progress", "pending_verification");

    public record Profile(String facilityName, String legalEntityName, String minSanteCode, String facilityCategory, String region, String healthDistrict, String physicalAddress,
                          Double gpsLat, Double gpsLng, String directorName, String directorPhone, String emergencyHotline, String operatingHours, Integer totalBedCapacity,
                          Integer activeAmbulances, String licenseNumber, String licenseValidUntil, String dhis2OrgUnitCode, Integer syncIntervalMinutes, String currency,
                          String onboardingStatus, long version, Instant updatedAt, String updatedBy) {}

    /** A partial update: {@code null} keeps the current value, as the TypeScript {@code {...current, ...updates}} merge does. */
    public record Patch(String facilityName, String legalEntityName, String minSanteCode, String facilityCategory, String region, String healthDistrict, String physicalAddress,
                        Double gpsLat, Double gpsLng, String directorName, String directorPhone, String emergencyHotline, String operatingHours, Integer totalBedCapacity,
                        Integer activeAmbulances, String licenseNumber, String licenseValidUntil, String dhis2OrgUnitCode, Integer syncIntervalMinutes, String currency,
                        String onboardingStatus) {}

    public static final class InvalidException extends RuntimeException {
        public InvalidException(String m) { super(m); }
    }

    private static <T> T pick(T patch, T cur) { return patch != null ? patch : cur; }

    /** Applies the patch to the current profile (or to an empty one) and validates the result. */
    public static Profile merge(Profile cur, Patch p, long nextVersion, Instant at, String actor) {
        Profile c = cur != null ? cur : new Profile(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, "XAF", null, 0, null, null);
        Profile n = new Profile(
                text(pick(p.facilityName(), c.facilityName()), "facilityName", 300), text(pick(p.legalEntityName(), c.legalEntityName()), "legalEntityName", 300),
                text(pick(p.minSanteCode(), c.minSanteCode()), "minSanteCode", 80), pick(p.facilityCategory(), c.facilityCategory()),
                text(pick(p.region(), c.region()), "region", 120), text(pick(p.healthDistrict(), c.healthDistrict()), "healthDistrict", 120),
                text(pick(p.physicalAddress(), c.physicalAddress()), "physicalAddress", 500), pick(p.gpsLat(), c.gpsLat()), pick(p.gpsLng(), c.gpsLng()),
                text(pick(p.directorName(), c.directorName()), "directorName", 200), text(pick(p.directorPhone(), c.directorPhone()), "directorPhone", 40),
                text(pick(p.emergencyHotline(), c.emergencyHotline()), "emergencyHotline", 40), text(pick(p.operatingHours(), c.operatingHours()), "operatingHours", 200),
                pick(p.totalBedCapacity(), c.totalBedCapacity()), pick(p.activeAmbulances(), c.activeAmbulances()),
                text(pick(p.licenseNumber(), c.licenseNumber()), "licenseNumber", 120), text(pick(p.licenseValidUntil(), c.licenseValidUntil()), "licenseValidUntil", 40),
                text(pick(p.dhis2OrgUnitCode(), c.dhis2OrgUnitCode()), "dhis2OrgUnitCode", 80), pick(p.syncIntervalMinutes(), c.syncIntervalMinutes()),
                pick(p.currency(), c.currency()), pick(p.onboardingStatus(), c.onboardingStatus()), nextVersion, at, actor);
        if (n.facilityName() == null) throw new InvalidException("facilityName is required");
        if (n.facilityCategory() != null && !CATEGORIES.contains(n.facilityCategory())) throw new InvalidException("invalid facilityCategory");
        if (n.onboardingStatus() != null && !ONBOARDING.contains(n.onboardingStatus())) throw new InvalidException("invalid onboardingStatus");
        if (!"XAF".equals(n.currency())) throw new InvalidException("currency must be XAF");
        if ((n.gpsLat() == null) != (n.gpsLng() == null)) throw new InvalidException("gpsCoordinates needs both lat and lng");
        if (n.gpsLat() != null && (n.gpsLat() < -90 || n.gpsLat() > 90 || n.gpsLng() < -180 || n.gpsLng() > 180)) throw new InvalidException("gpsCoordinates out of range");
        for (Integer v : new Integer[] {n.totalBedCapacity(), n.activeAmbulances(), n.syncIntervalMinutes()}) if (v != null && v < 0) throw new InvalidException("counts must not be negative");
        return n;
    }

    private static String text(String v, String field, int max) {
        if (v == null) return null;
        String t = v.strip();
        if (t.isEmpty()) return null;
        if (t.length() > max) throw new InvalidException(field + " is too long");
        return t;
    }
}
