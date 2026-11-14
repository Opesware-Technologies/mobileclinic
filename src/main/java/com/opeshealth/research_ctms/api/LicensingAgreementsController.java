package com.opeshealth.research_ctms.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.research_ctms.api.ResearchDtos.*;
import com.opeshealth.research_ctms.application.ResearchException;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.application.ResearchService;
import com.opeshealth.research_ctms.domain.Licensing.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** FINANCE/LEGAL-RISK: data-licensing agreements and their compensation balance. The agreement of a facility is addressed by its facility id. Admin-managed (placeholder). */
@RestController
@RequestMapping("/api/v1/research-ctms/licensing-agreements")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class LicensingAgreementsController extends ResearchApi {
    private final ResearchService service;

    public LicensingAgreementsController(ResearchService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    private static InKindCategory category(String v) { return parse(v, InKindCategory::fromDb, "preferredInKindCategory"); }

    @GetMapping
    public AgreementPage list(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.agreements(gate(), cursor, bounded(limit));
        return new AgreementPage(page.items().stream().map(ResearchDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{facilityId}")
    public AgreementView get(@PathVariable String facilityId) { return ResearchDtos.view(service.getAgreement(gate(), facilityId)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AgreementView create(@RequestBody AgreementRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return ResearchDtos.view(service.createAgreement(ctx, new ResearchService.AgreementInput(in.facilityId(), in.facilityName(), in.facilityCode(), parse(in.licenseType(), LicenseType::fromDb, "licenseType"),
                parseAll(in.purposesAllowed(), Purpose::fromDb, "purposesAllowed"), parse(in.complianceStandard(), Standard::fromDb, "complianceStandard"), in.enforceSafeHarborDeidentification(), in.prohibitReidentificationClause(),
                parse(in.compensationModel(), Compensation::fromDb, "compensationModel"), in.cashPerHundredRecordsXaf(), in.hybridCashPercentage(), in.hybridInKindPercentage(), in.preferredPartnerId(), category(in.preferredInKindCategory())), key));
    }

    @PutMapping("/{facilityId}")
    public AgreementView update(@PathVariable String facilityId, @RequestBody AgreementUpdateRequest in) {
        return ResearchDtos.view(service.updateAgreement(gate(), facilityId, new ResearchService.AgreementUpdate(parse(in.licenseType(), LicenseType::fromDb, "licenseType"), parseAll(in.purposesAllowed(), Purpose::fromDb, "purposesAllowed"),
                parse(in.complianceStandard(), Standard::fromDb, "complianceStandard"), parse(in.compensationModel(), Compensation::fromDb, "compensationModel"), in.hybridCashPercentage(), in.hybridInKindPercentage(), in.preferredPartnerId(),
                category(in.preferredInKindCategory()))));
    }

    /** pending_signature -> active; seals the terms with a SHA-256 hash. */
    @PostMapping("/{facilityId}/signature")
    public AgreementView sign(@PathVariable String facilityId, @RequestBody SignRequest in) { return ResearchDtos.view(service.sign(gate(), facilityId, in.signatoryDirectorName(), in.signatoryTitle())); }

    /** Records a cash payout instruction against the balance; no payment is executed. */
    @PostMapping("/{facilityId}/cash-payouts")
    @ResponseStatus(HttpStatus.CREATED)
    public LedgerView payout(@PathVariable String facilityId, @RequestBody PayoutRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        if (in.amountXaf() == null) throw new ResearchException(Kind.INVALID, "amountXaf is required");
        return ResearchDtos.view(service.cashPayout(ctx, facilityId, in.amountXaf(), in.payoutMethod(), in.accountDetails(), key));
    }

    @PostMapping("/{facilityId}/in-kind-claims")
    @ResponseStatus(HttpStatus.CREATED)
    public LedgerView claim(@PathVariable String facilityId, @RequestBody ClaimRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return ResearchDtos.view(service.claimInKind(ctx, facilityId, in.productId(), in.quantity() == null ? 1 : in.quantity(), key));
    }

    @GetMapping("/{facilityId}/ledger")
    public LedgerPage ledger(@PathVariable String facilityId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.ledger(gate(), facilityId, cursor, bounded(limit));
        return new LedgerPage(page.items().stream().map(ResearchDtos::view).toList(), page.nextCursor());
    }
}
