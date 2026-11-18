package com.opeshealth.governance.domain.policy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Module 77 controlled policy documents (verification required: ISO 9001:2015 7.5.2-7.5.3, ISO 15189:2022 8.3, written from memory). draft -> published -> (revise: draft, version + 1) -> retired.
 * The review interval is typed per document by the owner; nothing here is a clinical rule.
 */
public final class Policy {
    private Policy() {}

    public enum Status { DRAFT, PUBLISHED, RETIRED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    public record Document(String id, String title, String body, String ownerId, int reviewIntervalDays, int docVersion, Status status, Instant publishedAt, String publishedBy, LocalDate nextReviewDate,
                           String createdBy, Instant createdAt, Instant updatedAt, long version) {}

    public record Receipt(String policyId, int docVersion, String staffId, Instant acknowledgedAt) {}
}
