package com.opeshealth.platform.application.handoff;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Port: platform.handoff_pairing, platform.device_link, platform.handoff_transfer (tenant-bound transaction, forced RLS, no DELETE). */
public interface HandoffRepository {
    record Pairing(String id, String actorId, String facilityId, String codeHash, String matchHash, String status, int failedClaims, String pcBrowser, String pcOs,
                   String pcIp, String pcSessionId, String phoneLabel, Instant createdAt, Instant expiresAt, Instant claimedAt, Instant decidedAt, String linkId, long version) {
        public Pairing with(String status, int failedClaims, String phoneLabel, Instant expiresAt, Instant claimedAt, Instant decidedAt, String linkId) {
            return new Pairing(id, actorId, facilityId, codeHash, matchHash, status, failedClaims, pcBrowser, pcOs, pcIp, pcSessionId, phoneLabel, createdAt, expiresAt, claimedAt,
                    decidedAt, linkId, version + 1);
        }
    }

    record Link(String id, String actorId, String pairingId, String facilityId, String pcBrowser, String pcOs, String pcIp, String pcSessionId, String phoneLabel,
                Instant createdAt, Instant expiresAt, Instant revokedAt, String revokeReason, long version) {
        public boolean activeAt(Instant now) { return revokedAt == null && expiresAt.isAfter(now); }
    }

    record Transfer(String id, String actorId, String linkId, String target, String resourceType, String resourceId, long resourceVersion, String step, String facilityId,
                    Instant createdAt, Instant expiresAt, Instant acceptedAt, long version) {}

    void insertPairing(String tenantId, Pairing p);
    Optional<Pairing> findPairing(String tenantId, String id);
    /** Every pairing (any actor, any status) whose code hash matches. */
    List<Pairing> findPairingsByCode(String tenantId, String codeHash);
    /** The actor's pairings still open for a claim (pending, not expired). */
    List<Pairing> openPairingsOf(String tenantId, String actorId, Instant now);
    /** Optimistic update of the mutable fields (status, failed claims, phone label, expiry, timestamps, link); p.version() is the NEW version. */
    boolean updatePairing(String tenantId, Pairing p, long expectedVersion);

    void insertLink(String tenantId, Link l);
    Optional<Link> findLink(String tenantId, String id);
    List<Link> activeLinks(String tenantId, String actorId, Instant now, int limit);
    boolean revokeLink(String tenantId, String actorId, String id, Instant at, String reason);
    int revokeAllLinks(String tenantId, String actorId, Instant at, String reason);

    void insertTransfer(String tenantId, Transfer t);
    Optional<Transfer> findTransfer(String tenantId, String id);
    /** Unaccepted, unexpired transfers to {@code target} over the actor's active links; pcSessionId (target pc only) narrows to links of that browser session. */
    List<Transfer> pendingTransfers(String tenantId, String actorId, String target, String pcSessionId, Instant now, int limit);
    boolean acceptTransfer(String tenantId, String id, Instant at);
}
