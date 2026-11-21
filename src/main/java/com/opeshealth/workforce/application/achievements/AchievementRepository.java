package com.opeshealth.workforce.application.achievements;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Persistence port of "My achievements" (workforce.achievement_share and the caller's own staff record). */
public interface AchievementRepository {
    /** The caller's own staff record (linked login), display fields only. */
    record StaffProfile(String displayName, String roleLabel, String department, String staffNumber) {}

    record MetricCount(String key, long count) {}

    record Share(String id, String code, String actorId, String displayName, boolean nameVerified, String roleLabel, String department, String staffNumber,
                 String organisationName, String period, Instant periodFrom, Instant periodTo, String zone, List<MetricCount> metrics, String messageEn,
                 String messageFr, Instant createdAt, Instant revokedAt, long version) {
        public boolean revoked() { return revokedAt != null; }
    }

    /** What the public verification answers for one code: snapshot fields only (no tenant, actor or record ids). */
    record PublicShare(String displayName, boolean nameVerified, String roleLabel, String department, String staffNumber, String organisationName, String period,
                       Instant periodFrom, Instant periodTo, String zone, List<MetricCount> metrics, String messageEn, String messageFr, Instant createdAt, boolean revoked) {}

    Optional<StaffProfile> profile(String tenantId, String actorId);

    void insert(String tenantId, Share share);

    Optional<Share> find(String tenantId, String id);

    List<Share> listByOwner(String tenantId, String actorId, int limit);

    boolean revoke(String tenantId, String id, String actorId, Instant at, long expectedVersion);

    /** Public lookup by code through the narrow verifier function (no tenant context). */
    Optional<PublicShare> verify(String code);
}
