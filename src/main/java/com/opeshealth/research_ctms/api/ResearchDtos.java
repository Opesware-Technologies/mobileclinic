package com.opeshealth.research_ctms.api;

import com.opeshealth.research_ctms.application.ResearchRepository.LedgerEntry;
import com.opeshealth.research_ctms.domain.DeidPipelines.Pipeline;
import com.opeshealth.research_ctms.domain.Licensing.Agreement;
import com.opeshealth.research_ctms.domain.Licensing.Purpose;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.Entry;
import java.util.List;

/** Wire format of the research API (OpenAPI schemas in openapi/opes-v1.json). Amounts are whole XAF integers. The pseudonym salt of a pipeline is write-only. */
public final class ResearchDtos {
    private ResearchDtos() {}

    public record AgreementRequest(String facilityId, String facilityName, String facilityCode, String licenseType, List<String> purposesAllowed, String complianceStandard, Boolean enforceSafeHarborDeidentification,
                                   Boolean prohibitReidentificationClause, String compensationModel, Long cashPerHundredRecordsXaf, Integer hybridCashPercentage, Integer hybridInKindPercentage, String preferredPartnerId, String preferredInKindCategory) {}
    public record AgreementUpdateRequest(String licenseType, List<String> purposesAllowed, String complianceStandard, String compensationModel, Integer hybridCashPercentage, Integer hybridInKindPercentage, String preferredPartnerId, String preferredInKindCategory) {}
    public record SignRequest(String signatoryDirectorName, String signatoryTitle) {}
    public record PayoutRequest(Long amountXaf, String payoutMethod, String accountDetails) {}
    public record ClaimRequest(String productId, Integer quantity) {}
    public record AgreementView(String id, String facilityId, String facilityName, String facilityCode, String status, String licenseType, List<String> purposesAllowed, String complianceStandard, boolean enforceSafeHarborDeidentification,
                                boolean prohibitReidentificationClause, String compensationModel, long cashPerHundredRecordsXaf, Integer hybridCashPercentage, Integer hybridInKindPercentage, String preferredPartnerId, String preferredInKindCategory,
                                long totalRecordsContributed, long accruedCompensationBalanceXaf, long totalCashDisbursedXaf, long totalInKindClaimedValueXaf, String signatoryDirectorName, String signatoryTitle, String signedDate,
                                String legalContractHash, long version) {}
    public record AgreementPage(List<AgreementView> items, String nextCursor) {}
    public record LedgerView(String id, String facilityId, String kind, long amountXaf, long records, long balanceAfterXaf, String reference, String payoutMethod, String accountHint, String productId, String productName,
                             String partnerName, Integer quantity, String deliveryStatus, String estimatedArrival, String actor, String createdAt) {}
    public record LedgerPage(List<LedgerView> items, String nextCursor) {}

    public record ScrubbingRequest(String operationType, String selectedCategory, String categoryLabel, String outputFormat, Long recordCount, Long piiFieldsScrubbedCount, String complianceStandard, List<String> rulesApplied,
                                   String schemaValidationStatus, String certificateDigestShort, Boolean zeroPhiAttested, String timestamp) {}
    public record ScrubbingView(String logId, String timestamp, String operationType, String selectedCategory, String categoryLabel, String outputFormat, long recordCount, long piiFieldsScrubbedCount, String complianceStandard,
                                List<String> rulesApplied, String schemaValidationStatus, String certificateDigestShort, boolean zeroPhiAttested, String recordedBy) {}
    public record ScrubbingPage(List<ScrubbingView> items, String nextCursor) {}

    public record RuleRequest(String id, String name, String description, String ruleType, String pattern, String replacement, String scope, Boolean caseSensitive, Boolean enabled) {}
    public record StandardRulesDto(boolean scrubNames, boolean scrubPhones, boolean scrubEmails, boolean scrubDates, boolean scrubNationalIds, boolean scrubLocations, boolean clampOver89) {}
    public record PipelineRequest(String name, String description, String presetOrigin, String pseudonymSalt, String pseudonymPrefix, String ageStrategy, String temporalStrategy, String geoStrategy, StandardRulesDto standardRules, List<RuleRequest> customRules) {}
    public record RuleView(String id, String name, String description, String ruleType, String pattern, String replacement, String scope, boolean caseSensitive, boolean enabled) {}
    public record PipelineView(String id, String name, String description, String presetOrigin, boolean hasPseudonymSalt, String pseudonymPrefix, String ageStrategy, String temporalStrategy, String geoStrategy, StandardRulesDto standardRules,
                               List<RuleView> customRules, String createdAt, String updatedAt, String retiredAt, long version) {}
    public record PipelinePage(List<PipelineView> items, String nextCursor) {}

    private static String s(java.time.Instant i) { return i == null ? null : i.toString(); }

    public static AgreementView view(Agreement a) {
        var c = a.compensation();
        return new AgreementView(a.id(), a.facilityId(), a.facilityName(), a.facilityCode(), a.status().db(), a.terms().licenseType().db(), a.terms().purposesAllowed().stream().map(Purpose::db).sorted().toList(), a.terms().complianceStandard().db(),
                a.terms().enforceSafeHarbor(), a.terms().prohibitReidentification(), c.model().db(), c.cashPerHundredRecordsXaf(), c.hybridCashPercentage(), c.hybridInKindPercentage(), c.preferredPartnerId(),
                c.preferredCategory() == null ? null : c.preferredCategory().db(), a.totalRecordsContributed(), a.accruedBalanceXaf(), a.totalCashDisbursedXaf(), a.totalInKindClaimedXaf(), a.signatoryName(), a.signatoryTitle(), s(a.signedAt()),
                a.contractHash(), a.version());
    }

    public static LedgerView view(LedgerEntry e) {
        return new LedgerView(e.id(), e.facilityId(), e.kind(), e.amountXaf(), e.records(), e.balanceAfterXaf(), e.reference(), e.payoutMethod(), e.accountHint(), e.productId(), e.productName(), e.partnerName(), e.quantity(),
                e.deliveryStatus(), s(e.estimatedArrival()), e.actor(), s(e.createdAt()));
    }

    public static ScrubbingView view(Entry e) {
        return new ScrubbingView(e.logId(), s(e.occurredAt()), e.operation().name(), e.category().db(), e.categoryLabel(), e.format().db(), e.recordCount(), e.piiFieldsScrubbedCount(), e.complianceStandard(), e.rulesApplied(),
                e.validation().name(), e.certificateDigestShort(), e.zeroPhiAttested(), e.recordedByActor());
    }

    public static PipelineView view(Pipeline p) {
        var r = p.standardRules();
        return new PipelineView(p.id(), p.name(), p.description(), p.origin().db(), true, p.pseudonymPrefix(), p.age().db(), p.temporal().db(), p.geo().db(),
                new StandardRulesDto(r.scrubNames(), r.scrubPhones(), r.scrubEmails(), r.scrubDates(), r.scrubNationalIds(), r.scrubLocations(), r.clampOver89()),
                p.customRules().stream().map(x -> new RuleView(x.id(), x.name(), x.description(), x.ruleType().db(), x.pattern(), x.replacement(), x.scope().db(), x.caseSensitive(), x.enabled())).toList(), s(p.createdAt()), s(p.updatedAt()),
                s(p.retiredAt()), p.version());
    }
}
