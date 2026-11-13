package com.opeshealth.public_health.domain;

import java.time.Instant;
import java.time.LocalDate;

/** Public-health advisory (epidemic / vaccination / ministry notice). TypeScript only published and listed them (D38). */
public record Alert(String id, String facilityId, String title, Category category, Severity severity, LocalDate publishedDate, String description, String region, String actionRequired,
                    String publishedByActor, Instant publishedAt, long version) {

    public static class AlertValidationException extends RuntimeException {
        public AlertValidationException(String m) { super(m); }
    }

    public enum Category { EPIDEMIC, VACCINATION, MINISTRY_NOTICE;
        public String db() { return name().toLowerCase(); }
        public static Category fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Severity { LOW, MEDIUM, HIGH, CRITICAL;
        public String db() { return name().toLowerCase(); }
        public static Severity fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public Alert {
        if (title == null || title.isBlank()) throw new AlertValidationException("title is required");
        if (description == null || description.isBlank()) throw new AlertValidationException("description is required");
        if (category == null || severity == null) throw new AlertValidationException("category and severity are required");
    }
}
