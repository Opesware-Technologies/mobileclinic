package com.opeshealth.platform.domain;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Public facility ID {@code <TYPE>-<CC>-<CODE>} (owner decision), e.g. {@code PHA-CM-1HSMN4}. TYPE: PHA pharmacy, HOS hospital, CLI clinic / health centre,
 * LAB laboratory, IMG imaging centre. CC: ISO 3166-1 alpha-2. CODE: 4-9 characters (default 6) of the Crockford-style alphabet without I, L, O, U.
 * The database assigns it on insert (V60670 trigger, same alphabet and prefix rules); this class is the Java mirror for validation and tests.
 * Internal ids (tenant_id, facility_id) are unchanged. Immutable once assigned.
 */
public final class FacilityPublicCode {
    public static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    public static final int DEFAULT_LENGTH = 6, MIN_LENGTH = 4, MAX_LENGTH = 9, MAX_TOTAL = 16;
    public static final Pattern FORMAT = Pattern.compile("^(PHA|HOS|CLI|LAB|IMG)-[A-Z]{2}-[0-9A-HJKMNP-TV-Z]{4,9}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    private FacilityPublicCode() {}

    /** Prefix for a web facility type (pharmacy, hospital, clinic, health_centre, laboratory, imaging_centre); unknown = CLI. */
    public static String prefixFor(String facilityType) {
        String t = facilityType == null ? "" : facilityType.toLowerCase(Locale.ROOT);
        if (t.contains("pharm")) return "PHA";
        if (t.contains("laborat") || t.equals("lab")) return "LAB";
        if (t.contains("imaging") || t.contains("radiolog")) return "IMG";
        if (t.contains("hospital")) return "HOS";
        return "CLI";
    }

    public static String generate(String facilityType, String countryCode, int length) {
        if (length < MIN_LENGTH || length > MAX_LENGTH) throw new IllegalArgumentException("code length must be " + MIN_LENGTH + "-" + MAX_LENGTH);
        if (countryCode == null || !countryCode.matches("^[A-Z]{2}$")) throw new IllegalArgumentException("country code must be ISO 3166-1 alpha-2 (upper case)");
        StringBuilder s = new StringBuilder(prefixFor(facilityType)).append('-').append(countryCode).append('-');
        for (int i = 0; i < length; i++) s.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return s.toString();
    }

    public static String generate(String facilityType, String countryCode) { return generate(facilityType, countryCode, DEFAULT_LENGTH); }

    public static boolean isValid(String code) { return code != null && code.length() <= MAX_TOTAL && FORMAT.matcher(code).matches(); }
}
