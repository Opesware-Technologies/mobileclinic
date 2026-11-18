package com.opeshealth.outpatient_clinical.domain.flow;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Optional;

/**
 * G1 clinic flow settings (D1300). Every key is UNSET until a clinic records a decision; nothing here is a clinical or financial default. The numeric
 * bounds only reject nonsense input (technical sanity), they are not rules.
 */
public record FlowSetting(Key key, String value, String decisionReference, String updatedBy, java.time.Instant updatedAt, long version) {

    public enum Scope { SCHEDULING, QUEUE, REFERRAL }

    public enum Key {
        OVERBOOKING_LIMIT(Scope.SCHEDULING, 0, 100), REMINDER_LEAD_MINUTES(Scope.SCHEDULING, 1, 43200), RECURRENCE_MAX_OCCURRENCES(Scope.SCHEDULING, 1, 366),
        WAIT_TARGET_MINUTES(Scope.QUEUE, 1, 1440), QUEUE_TIMEZONE(Scope.QUEUE, 0, 0), REFERRAL_FOLLOWUP_DAYS(Scope.REFERRAL, 1, 365);

        private final Scope scope; private final int min, max;
        Key(Scope scope, int min, int max) { this.scope = scope; this.min = min; this.max = max; }
        public Scope scope() { return scope; }
        public String db() { return name().toLowerCase(); }
        public static Key fromDb(String v) { return Arrays.stream(values()).filter(k -> k.db().equalsIgnoreCase(v)).findFirst().orElseThrow(() -> new IllegalArgumentException("unknown setting " + v)); }

        /** Normalised value, or IllegalArgumentException. */
        public String normalise(String raw) {
            if (raw == null || raw.isBlank()) throw new IllegalArgumentException("value is required");
            String v = raw.trim();
            if (this == QUEUE_TIMEZONE) {
                try { return ZoneId.of(v).getId(); } catch (DateTimeException e) { throw new IllegalArgumentException("value must be an IANA time zone id"); }
            }
            try {
                int n = Integer.parseInt(v);
                if (n < min || n > max) throw new IllegalArgumentException("value must be between " + min + " and " + max);
                return Integer.toString(n);
            } catch (NumberFormatException e) { throw new IllegalArgumentException("value must be a whole number"); }
        }
    }

    public Optional<Integer> asInt() { return Optional.of(Integer.parseInt(value)); }
}
