package com.opeshealth.diagnostics.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Port for the W3 laboratory and radiology controls (D1051-D1061); every method runs inside the service's tenant-scoped transaction. */
public interface W3DiagnosticsRepository {
    record Signer(String id, String kind, String actorId, String displayName, String licenceNumber, String addedBy, Instant addedAt, String revokedBy, Instant revokedAt, String revokeReason, long version) {
        public boolean active() { return revokedAt == null; }
    }

    record Reference(String id, String testName, String parameter, String unit, String method, String sex, Integer ageMinYears, Integer ageMaxYears, BigDecimal low, BigDecimal high,
                     BigDecimal criticalLow, BigDecimal criticalHigh, String createdBy, Instant createdAt, String retiredBy, Instant retiredAt, String retireReason, long version) {}

    record Setting(boolean requireSeparateVerifier, String updatedBy, Instant updatedAt, long version) {}

    record ResultVersion(String labOrderId, int versionNo, String kind, String resultsJson, String interpretation, String reason, boolean hasCritical, String signedBy, Instant signedAt) {}

    record Escalation(String id, String labOrderId, int resultVersionNo, String recordedBy, String calledPersonName, String calledPersonRole, String method, Instant calledAt,
                      boolean readBackConfirmed, String note, Instant recordedAt) {}

    record SiteCode(String facilityId, String code, String setBy, Instant setAt) {}

    Optional<String> siteCode(String tenantId, String facilityId);
    List<SiteCode> siteCodes(String tenantId);
    /** False when the facility already has a code or the code belongs to another facility. */
    boolean insertSiteCode(String tenantId, SiteCode c);
    boolean accessionTaken(String tenantId, String accession);
    boolean studyNumberTaken(String tenantId, String number);

    void insertSigner(String tenantId, Signer s);
    Optional<Signer> findSigner(String tenantId, String id, boolean forUpdate);
    boolean activeSigner(String tenantId, String kind, String actorId);
    List<Signer> signers(String tenantId, String kind, boolean activeOnly);
    boolean revokeSigner(String tenantId, String id, String by, Instant at, String reason, long expectedVersion);
    /** The kind of an active signer for the actor, first match of the given kinds. */
    Optional<String> activeSignerKind(String tenantId, List<String> kinds, String actorId);

    Optional<Setting> setting(String tenantId);
    boolean saveSetting(String tenantId, boolean requireSeparate, String by, Instant at, long expectedVersion);

    void insertReference(String tenantId, Reference r);
    Optional<Reference> findReference(String tenantId, String id, boolean forUpdate);
    List<Reference> references(String tenantId, String testName, boolean activeOnly);
    boolean retireReference(String tenantId, String id, String by, Instant at, String reason, long expectedVersion);
    /** Active references for one test parameter. */
    List<Reference> activeReferences(String tenantId, String testName, String parameter);

    void insertVersion(String tenantId, String facilityId, ResultVersion v);
    List<ResultVersion> versions(String tenantId, String labOrderId);
    int latestVersionNo(String tenantId, String labOrderId);

    void insertEscalation(String tenantId, String facilityId, Escalation e);
    List<Escalation> escalations(String tenantId, String labOrderId);

    boolean markStudySigned(String tenantId, String studyId, String actor, String signerKind, Instant at);
    Optional<SignedInfo> signedInfo(String tenantId, String studyId);
    record SignedInfo(String source, String legacySource, String signedBy, String signerKind, Instant signedAt) {}
}
