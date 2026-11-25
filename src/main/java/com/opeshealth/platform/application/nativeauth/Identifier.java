package com.opeshealth.platform.application.nativeauth;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A sign-in identifier typed by the user: email, phone number or staff ID. Phone numbers are normalised to E.164 with a configurable default country
 * (Cameroon +237: national numbers have 9 digits). An input that could be both a phone number and a staff ID (all digits) yields both candidates,
 * phone first; the broker accepts a candidate only when exactly one enabled account matches it.
 */
public record Identifier(Type type, String value) {
    public enum Type { EMAIL, PHONE, STAFF_ID }

    static final int MAX_LENGTH = 254;
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]{1,64}@[^\\s@]{1,189}\\.[^\\s@.]{2,63}$");
    private static final Pattern STAFF_ID = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._/-]{1,39}$");
    private static final Pattern PHONE_CHARS = Pattern.compile("^\\+?[0-9 ()./-]{6,24}$");

    /** Candidate interpretations, most specific first; empty for an input that cannot be an identifier. */
    public static List<Identifier> candidates(String raw, String defaultCountryCode) {
        List<Identifier> out = new ArrayList<>();
        if (raw == null) return out;
        String s = raw.strip();
        if (s.isEmpty() || s.length() > MAX_LENGTH) return out;
        if (s.indexOf('@') >= 0) {
            if (EMAIL.matcher(s).matches()) out.add(new Identifier(Type.EMAIL, s.toLowerCase(Locale.ROOT)));
            return out;
        }
        String phone = e164(s, defaultCountryCode);
        if (phone != null) out.add(new Identifier(Type.PHONE, phone));
        if (STAFF_ID.matcher(s).matches()) out.add(new Identifier(Type.STAFF_ID, staffId(s)));
        return out;
    }

    private static final Pattern STAFF_PREFIXED = Pattern.compile("^([A-Z]{2,10})[- ]?([0-9]{3,12})$");

    /** Staff IDs are case-insensitive and accepted with or without the dash: {@code pharm000123} and {@code PHARM-000123} both give {@code PHARM-000123}. */
    public static String staffId(String raw) {
        String u = raw.strip().toUpperCase(Locale.ROOT);
        java.util.regex.Matcher m = STAFF_PREFIXED.matcher(u);
        return m.matches() ? m.group(1) + "-" + m.group(2) : u;
    }

    /** E.164 form ({@code +} and 8-15 digits) or null. {@code 6XXXXXXXX} (9 digits) gets the default country; {@code 00} is read as {@code +}. */
    public static String e164(String raw, String defaultCountryCode) {
        if (raw == null) return null;
        String s = raw.strip();
        if (!PHONE_CHARS.matcher(s).matches()) return null;
        boolean plus = s.startsWith("+");
        String d = s.replaceAll("[^0-9]", "");
        if (!plus && d.startsWith("00")) { plus = true; d = d.substring(2); }
        String cc = defaultCountryCode == null ? "" : defaultCountryCode.replaceAll("[^0-9]", "");
        if (!plus) {
            if (!cc.isEmpty() && d.startsWith(cc) && d.length() == cc.length() + 9) plus = true;
            else if (d.length() == 9 && !cc.isEmpty()) { d = cc + d; plus = true; }
            else if (d.length() == 10 && d.startsWith("0") && !cc.isEmpty()) { d = cc + d.substring(1); plus = true; }
        }
        if (!plus || d.length() < 8 || d.length() > 15 || d.startsWith("0")) return null;
        return "+" + d;
    }
}
