package com.opeshealth.mobileclinic.domains.revenue_finance;

import com.opeshealth.mobileclinic.kernel.DomainEvent;
import com.opeshealth.mobileclinic.kernel.OutboxEventService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Repository;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Domain I: Revenue Cycle & Finance (Modules 50–57)
 * - 50: ★ Tariff, Price List & Package Management (XAF tariffs per payer, surgical/maternity packages)
 * - 51: Billing & Revenue Cycle (Split billing, co-pay, multi-payer)
 * - 52: Insurance, Third-Party Payers & Claims (Payer conventions, Letters of Guarantee / Prise en Charge)
 * - 53: Cashier, POS & Digital Payments (MTN MoMo, Orange Money, Cashier Shift opening/closing & float reconciliation)
 * - 54: Clinical Coding & Documentation Improvement (DRG grouper)
 * - 55: General Ledger & Accounting (SYSCOHADA Chart of Accounts 411/521/571/706)
 * - 56: ★ Budgeting, Treasury & Fixed Assets
 * - 57: Charity, Donor & Grant Management
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.legacy.enabled", havingValue = "true", matchIfMissing = true)
@RestController
@RequestMapping("/api/v1/domain-i")
@CrossOrigin(origins = "*")
@Tag(name = "Domain I — Revenue Cycle, Prise en Charge, Cashier Shifts & SYSCOHADA GL (Modules 50–57)")
public class RevenueFinanceDomainController {

    @Entity
    @Table(name = "dom_i_payer_conventions")
    public static class PayerConventionEntity {
        @Id
        private String id;
        private String conventionCode;
        private String payerName;
        private String payerCategory; // INSURER, MUTUELLE, EMPLOYER, UHC_CSU
        private Integer defaultCoveragePct;
        private Long annualCeilingXaf;
        private String status;

        public PayerConventionEntity() {}

        public PayerConventionEntity(String id, String conventionCode, String payerName,
                                     String payerCategory, Integer defaultCoveragePct,
                                     Long annualCeilingXaf, String status) {
            this.id = id;
            this.conventionCode = conventionCode;
            this.payerName = payerName;
            this.payerCategory = payerCategory;
            this.defaultCoveragePct = defaultCoveragePct;
            this.annualCeilingXaf = annualCeilingXaf;
            this.status = status;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getConventionCode() { return conventionCode; }
        public void setConventionCode(String conventionCode) { this.conventionCode = conventionCode; }
        public String getPayerName() { return payerName; }
        public void setPayerName(String payerName) { this.payerName = payerName; }
        public String getPayerCategory() { return payerCategory; }
        public void setPayerCategory(String payerCategory) { this.payerCategory = payerCategory; }
        public Integer getDefaultCoveragePct() { return defaultCoveragePct; }
        public void setDefaultCoveragePct(Integer defaultCoveragePct) { this.defaultCoveragePct = defaultCoveragePct; }
        public Long getAnnualCeilingXaf() { return annualCeilingXaf; }
        public void setAnnualCeilingXaf(Long annualCeilingXaf) { this.annualCeilingXaf = annualCeilingXaf; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }

    @Entity
    @Table(name = "dom_i_prise_en_charge")
    public static class PriseEnChargeEntity {
        @Id
        private String id;
        private String pecNumber;
        private String conventionId;
        private String payerName;
        private String patientId;
        private String patientName;
        private Integer coveragePct;
        private Long ceilingAmountXaf;
        private Long consumedAmountXaf;
        private String authorizedBy;
        private String status; // ACTIVE, EXHAUSTED, EXPIRED
        private String issuedAt;

        public PriseEnChargeEntity() {}

        public PriseEnChargeEntity(String id, String pecNumber, String conventionId, String payerName,
                                   String patientId, String patientName, Integer coveragePct,
                                   Long ceilingAmountXaf, Long consumedAmountXaf, String authorizedBy, String status) {
            this.id = id;
            this.pecNumber = pecNumber;
            this.conventionId = conventionId;
            this.payerName = payerName;
            this.patientId = patientId;
            this.patientName = patientName;
            this.coveragePct = coveragePct;
            this.ceilingAmountXaf = ceilingAmountXaf;
            this.consumedAmountXaf = consumedAmountXaf;
            this.authorizedBy = authorizedBy;
            this.status = status;
            this.issuedAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getPecNumber() { return pecNumber; }
        public void setPecNumber(String pecNumber) { this.pecNumber = pecNumber; }
        public String getConventionId() { return conventionId; }
        public void setConventionId(String conventionId) { this.conventionId = conventionId; }
        public String getPayerName() { return payerName; }
        public void setPayerName(String payerName) { this.payerName = payerName; }
        public String getPatientId() { return patientId; }
        public void setPatientId(String patientId) { this.patientId = patientId; }
        public String getPatientName() { return patientName; }
        public void setPatientName(String patientName) { this.patientName = patientName; }
        public Integer getCoveragePct() { return coveragePct; }
        public void setCoveragePct(Integer coveragePct) { this.coveragePct = coveragePct; }
        public Long getCeilingAmountXaf() { return ceilingAmountXaf; }
        public void setCeilingAmountXaf(Long ceilingAmountXaf) { this.ceilingAmountXaf = ceilingAmountXaf; }
        public Long getConsumedAmountXaf() { return consumedAmountXaf; }
        public void setConsumedAmountXaf(Long consumedAmountXaf) { this.consumedAmountXaf = consumedAmountXaf; }
        public String getAuthorizedBy() { return authorizedBy; }
        public void setAuthorizedBy(String authorizedBy) { this.authorizedBy = authorizedBy; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getIssuedAt() { return issuedAt; }
        public void setIssuedAt(String issuedAt) { this.issuedAt = issuedAt; }
    }

    @Entity
    @Table(name = "dom_i_cashier_shifts")
    public static class CashierShiftEntity {
        @Id
        private String id;
        private String shiftCode;
        private String cashierName;
        private String deskName;
        private Long openingFloatXaf;
        private Long cashCollectedXaf;
        private Long mtnMomoCollectedXaf;
        private Long orangeMoneyCollectedXaf;
        private Long expectedClosingCashXaf;
        private Long countedPhysicalCashXaf;
        private Long varianceXaf;
        private String supervisorSignOff;
        private String status; // OPEN, CLOSED_BALANCED, CLOSED_VARIANCE
        private String openedAt;
        private String closedAt;

        public CashierShiftEntity() {}

        public CashierShiftEntity(String id, String shiftCode, String cashierName, String deskName,
                                  Long openingFloatXaf, Long cashCollectedXaf, Long mtnMomoCollectedXaf,
                                  Long orangeMoneyCollectedXaf, String status) {
            this.id = id;
            this.shiftCode = shiftCode;
            this.cashierName = cashierName;
            this.deskName = deskName;
            this.openingFloatXaf = openingFloatXaf;
            this.cashCollectedXaf = cashCollectedXaf;
            this.mtnMomoCollectedXaf = mtnMomoCollectedXaf;
            this.orangeMoneyCollectedXaf = orangeMoneyCollectedXaf;
            this.expectedClosingCashXaf = openingFloatXaf + cashCollectedXaf;
            this.status = status;
            this.openedAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getShiftCode() { return shiftCode; }
        public void setShiftCode(String shiftCode) { this.shiftCode = shiftCode; }
        public String getCashierName() { return cashierName; }
        public void setCashierName(String cashierName) { this.cashierName = cashierName; }
        public String getDeskName() { return deskName; }
        public void setDeskName(String deskName) { this.deskName = deskName; }
        public Long getOpeningFloatXaf() { return openingFloatXaf; }
        public void setOpeningFloatXaf(Long openingFloatXaf) { this.openingFloatXaf = openingFloatXaf; }
        public Long getCashCollectedXaf() { return cashCollectedXaf; }
        public void setCashCollectedXaf(Long cashCollectedXaf) { this.cashCollectedXaf = cashCollectedXaf; }
        public Long getMtnMomoCollectedXaf() { return mtnMomoCollectedXaf; }
        public void setMtnMomoCollectedXaf(Long mtnMomoCollectedXaf) { this.mtnMomoCollectedXaf = mtnMomoCollectedXaf; }
        public Long getOrangeMoneyCollectedXaf() { return orangeMoneyCollectedXaf; }
        public void setOrangeMoneyCollectedXaf(Long orangeMoneyCollectedXaf) { this.orangeMoneyCollectedXaf = orangeMoneyCollectedXaf; }
        public Long getExpectedClosingCashXaf() { return expectedClosingCashXaf; }
        public void setExpectedClosingCashXaf(Long expectedClosingCashXaf) { this.expectedClosingCashXaf = expectedClosingCashXaf; }
        public Long getCountedPhysicalCashXaf() { return countedPhysicalCashXaf; }
        public void setCountedPhysicalCashXaf(Long countedPhysicalCashXaf) { this.countedPhysicalCashXaf = countedPhysicalCashXaf; }
        public Long getVarianceXaf() { return varianceXaf; }
        public void setVarianceXaf(Long varianceXaf) { this.varianceXaf = varianceXaf; }
        public String getSupervisorSignOff() { return supervisorSignOff; }
        public void setSupervisorSignOff(String supervisorSignOff) { this.supervisorSignOff = supervisorSignOff; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getOpenedAt() { return openedAt; }
        public void setOpenedAt(String openedAt) { this.openedAt = openedAt; }
        public String getClosedAt() { return closedAt; }
        public void setClosedAt(String closedAt) { this.closedAt = closedAt; }
    }

    private final PayerConventionRepository conventionRepository;
    private final PriseEnChargeRepository pecRepository;
    private final CashierShiftRepository shiftRepository;
    private final OutboxEventService outboxService;

    public RevenueFinanceDomainController(
            PayerConventionRepository conventionRepository,
            PriseEnChargeRepository pecRepository,
            CashierShiftRepository shiftRepository,
            OutboxEventService outboxService) {
        this.conventionRepository = conventionRepository;
        this.pecRepository = pecRepository;
        this.shiftRepository = shiftRepository;
        this.outboxService = outboxService;
    }

    @PostConstruct
    public void seedData() {
        if (conventionRepository.count() == 0) {
            conventionRepository.saveAll(List.of(
                new PayerConventionEntity("conv-01", "CONV-CMR-2026-01", "ASCOMA Cameroun S.A.", "INSURER", 80, 5000000L, "ACTIVE"),
                new PayerConventionEntity("conv-02", "CONV-CMR-2026-02", "Activa Assurances (Santé Corporate)", "INSURER", 85, 10000000L, "ACTIVE"),
                new PayerConventionEntity("conv-03", "CONV-CMR-2026-03", "ENEO Cameroon Corporate Health Fund", "EMPLOYER", 90, 7500000L, "ACTIVE"),
                new PayerConventionEntity("conv-04", "CONV-CMR-2026-04", "Couverture Santé Universelle (CSU - MINSANTE)", "UHC_CSU", 70, 1500000L, "ACTIVE")
            ));
        }
        if (pecRepository.count() == 0) {
            pecRepository.saveAll(List.of(
                new PriseEnChargeEntity("pec-01", "PEC-CM-2026-8841", "conv-01", "ASCOMA Cameroun S.A.",
                    "p-101", "Maria Elena Santos", 80, 450000L, 125000L, "Dr. Fouda (Médecin Conseil ASCOMA)", "ACTIVE"),
                new PriseEnChargeEntity("pec-02", "PEC-CM-2026-8842", "conv-03", "ENEO Cameroon Corporate Health Fund",
                    "p-102", "Jean-Luc Dubois", 90, 800000L, 320000L, "Direction RH ENEO Douala", "ACTIVE")
            ));
        }
        if (shiftRepository.count() == 0) {
            shiftRepository.save(new CashierShiftEntity(
                "shift-01", "CSH-20261112-01", "Mme. Chantal Ngo (Caissière Principale)",
                "Caisse Centrale Accueil #1", 50000L, 285000L, 410000L, 195000L, "OPEN"
            ));
        }
    }

    @GetMapping("/conventions")
    @Operation(summary = "Module 50 & 52: List Cameroon Payer Conventions (ASCOMA, Activa, ENEO, CSU)")
    public List<PayerConventionEntity> getConventions() {
        return conventionRepository.findAll();
    }

    @GetMapping("/prise-en-charge")
    @Operation(summary = "Module 52: List Letters of Guarantee (Prise en Charge) with XAF ceilings")
    public List<PriseEnChargeEntity> getPriseEnCharge() {
        return pecRepository.findAll();
    }

    @PostMapping("/prise-en-charge")
    @Operation(summary = "Module 52: Issue new Prise en Charge voucher & publish PriseEnChargeIssued event")
    public ResponseEntity<PriseEnChargeEntity> issuePriseEnCharge(@RequestBody PriseEnChargeEntity pec) {
        if (pec.getId() == null) pec.setId("pec-" + UUID.randomUUID().toString().substring(0, 6));
        if (pec.getPecNumber() == null) pec.setPecNumber("PEC-CM-2026-" + (8840 + pecRepository.count() + 1));
        if (pec.getConsumedAmountXaf() == null) pec.setConsumedAmountXaf(0L);
        if (pec.getStatus() == null) pec.setStatus("ACTIVE");
        pec.setIssuedAt(Instant.now().toString());
        PriseEnChargeEntity saved = pecRepository.save(pec);

        outboxService.publish(DomainEvent.create(
            "PriseEnChargeIssued", "DOMAIN_I", "PriseEnCharge", saved.getId(), "th-hgy-001",
            saved.getAuthorizedBy(), "{\"pecNumber\":\"" + saved.getPecNumber() + "\",\"ceilingXaf\":" + saved.getCeilingAmountXaf() + "}"
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/cashier-shifts")
    @Operation(summary = "Module 53: List Cashier Shifts with XAF float & MTN/Orange Money totals")
    public List<CashierShiftEntity> getCashierShifts() {
        return shiftRepository.findAll();
    }

    @PostMapping("/cashier-shifts")
    @Operation(summary = "Module 53: Open new Cashier Shift with XAF float")
    public ResponseEntity<CashierShiftEntity> openCashierShift(@RequestBody CashierShiftEntity shift) {
        if (shift.getId() == null) shift.setId("shift-" + UUID.randomUUID().toString().substring(0, 6));
        if (shift.getShiftCode() == null) shift.setShiftCode("CSH-20261112-0" + (shiftRepository.count() + 1));
        if (shift.getCashCollectedXaf() == null) shift.setCashCollectedXaf(0L);
        if (shift.getMtnMomoCollectedXaf() == null) shift.setMtnMomoCollectedXaf(0L);
        if (shift.getOrangeMoneyCollectedXaf() == null) shift.setOrangeMoneyCollectedXaf(0L);
        shift.setExpectedClosingCashXaf(shift.getOpeningFloatXaf() + shift.getCashCollectedXaf());
        shift.setStatus("OPEN");
        shift.setOpenedAt(Instant.now().toString());
        return ResponseEntity.status(HttpStatus.CREATED).body(shiftRepository.save(shift));
    }

    @PostMapping("/cashier-shifts/{shiftId}/close")
    @Operation(summary = "Module 53: Close Cashier Shift & calculate physical cash variance in XAF")
    public ResponseEntity<CashierShiftEntity> closeCashierShift(
            @PathVariable String shiftId,
            @RequestParam Long countedPhysicalCashXaf,
            @RequestParam(defaultValue = "Chef Comptable SYSCOHADA") String supervisorSignOff) {
        return shiftRepository.findById(shiftId)
            .map(shift -> {
                long expected = shift.getExpectedClosingCashXaf() != null
                    ? shift.getExpectedClosingCashXaf()
                    : (shift.getOpeningFloatXaf() + shift.getCashCollectedXaf());
                long variance = countedPhysicalCashXaf - expected;
                shift.setCountedPhysicalCashXaf(countedPhysicalCashXaf);
                shift.setVarianceXaf(variance);
                shift.setSupervisorSignOff(supervisorSignOff);
                shift.setStatus(variance == 0 ? "CLOSED_BALANCED" : "CLOSED_VARIANCE");
                shift.setClosedAt(Instant.now().toString());
                return ResponseEntity.ok(shiftRepository.save(shift));
            })
            .orElse(ResponseEntity.notFound().build());
    }
}

@Repository
interface PayerConventionRepository extends JpaRepository<RevenueFinanceDomainController.PayerConventionEntity, String> {}

@Repository
interface PriseEnChargeRepository extends JpaRepository<RevenueFinanceDomainController.PriseEnChargeEntity, String> {}

@Repository
interface CashierShiftRepository extends JpaRepository<RevenueFinanceDomainController.CashierShiftEntity, String> {}
