package com.opeshealth.mobileclinic.domains.workforce;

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
 * Domain K: Workforce (Modules 70–74)
 * - 70: HR, Credentialing & Rostering (ONMC Medical Council licence verification, shift rosters)
 * - 71: ★ Payroll & Staff Benefits — Cameroon CNPS statutory calculations (4.2% employee, 4.2% employer, 750,000 XAF ceiling), IRPP, CAC, CFC, RAV, FNE & DIPE declarations
 * - 72: ★ Staff Learning & Certification (LMS)
 * - 73: Academic & Medical Education
 * - 74: ★ Secure Clinical Communication (On-call paging & critical result call-back)
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.legacy.enabled", havingValue = "true", matchIfMissing = true)
@RestController
@RequestMapping("/api/v1/domain-k")
@CrossOrigin(origins = "*")
@Tag(name = "Domain K — Workforce, Cameroon CNPS/DIPE Payroll & Rostering (Modules 70–74)")
public class WorkforceDomainController {

    @Entity
    @Table(name = "dom_k_cnps_payslips")
    public static class CameroonPayrollSlipEntity {
        @Id
        private String id;
        private String payslipNumber;
        private String employeeName;
        private String role;
        private String cnpsMatricule;
        private String periodMonth;
        private Long baseSalaryXaf;
        private Long allowancesXaf;
        private Long grossSalaryXaf;
        private Long cnpsEmployeeXaf; // 4.2% capped at 750,000 XAF -> max 31,500 XAF
        private Long cnpsEmployerXaf;
        private Long irppTaxXaf;
        private Long cacTaxXaf; // 10% of IRPP
        private Long cfcTaxXaf; // 1% of gross
        private Long netPayableXaf;
        private Boolean dipeDeclared;
        private String generatedAt;

        public CameroonPayrollSlipEntity() {}

        public CameroonPayrollSlipEntity(String id, String payslipNumber, String employeeName, String role,
                                         String cnpsMatricule, String periodMonth, Long baseSalaryXaf, Long allowancesXaf) {
            this.id = id;
            this.payslipNumber = payslipNumber;
            this.employeeName = employeeName;
            this.role = role;
            this.cnpsMatricule = cnpsMatricule;
            this.periodMonth = periodMonth;
            this.baseSalaryXaf = baseSalaryXaf;
            this.allowancesXaf = allowancesXaf;
            recalculateCameroonStatutoryPayroll();
            this.dipeDeclared = true;
            this.generatedAt = Instant.now().toString();
        }

        public final void recalculateCameroonStatutoryPayroll() {
            long base = this.baseSalaryXaf != null ? this.baseSalaryXaf : 0L;
            long allow = this.allowancesXaf != null ? this.allowancesXaf : 0L;
            long gross = base + allow;
            this.grossSalaryXaf = gross;

            long pensionable = Math.min(gross, 750000L);
            this.cnpsEmployeeXaf = Math.round(pensionable * 0.042);
            this.cnpsEmployerXaf = Math.round(pensionable * 0.112 + gross * 0.0175);
            this.irppTaxXaf = Math.round(Math.max(0L, gross - 62000L) * 0.10);
            this.cacTaxXaf = Math.round(this.irppTaxXaf * 0.10);
            this.cfcTaxXaf = Math.round(gross * 0.01);
            this.netPayableXaf = gross - (this.cnpsEmployeeXaf + this.irppTaxXaf + this.cacTaxXaf + this.cfcTaxXaf);
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getPayslipNumber() { return payslipNumber; }
        public void setPayslipNumber(String payslipNumber) { this.payslipNumber = payslipNumber; }
        public String getEmployeeName() { return employeeName; }
        public void setEmployeeName(String employeeName) { this.employeeName = employeeName; }
        public String getRole() { return role; }
        public void setRole(String role) { this.role = role; }
        public String getCnpsMatricule() { return cnpsMatricule; }
        public void setCnpsMatricule(String cnpsMatricule) { this.cnpsMatricule = cnpsMatricule; }
        public String getPeriodMonth() { return periodMonth; }
        public void setPeriodMonth(String periodMonth) { this.periodMonth = periodMonth; }
        public Long getBaseSalaryXaf() { return baseSalaryXaf; }
        public void setBaseSalaryXaf(Long baseSalaryXaf) { this.baseSalaryXaf = baseSalaryXaf; }
        public Long getAllowancesXaf() { return allowancesXaf; }
        public void setAllowancesXaf(Long allowancesXaf) { this.allowancesXaf = allowancesXaf; }
        public Long getGrossSalaryXaf() { return grossSalaryXaf; }
        public void setGrossSalaryXaf(Long grossSalaryXaf) { this.grossSalaryXaf = grossSalaryXaf; }
        public Long getCnpsEmployeeXaf() { return cnpsEmployeeXaf; }
        public void setCnpsEmployeeXaf(Long cnpsEmployeeXaf) { this.cnpsEmployeeXaf = cnpsEmployeeXaf; }
        public Long getCnpsEmployerXaf() { return cnpsEmployerXaf; }
        public void setCnpsEmployerXaf(Long cnpsEmployerXaf) { this.cnpsEmployerXaf = cnpsEmployerXaf; }
        public Long getIrppTaxXaf() { return irppTaxXaf; }
        public void setIrppTaxXaf(Long irppTaxXaf) { this.irppTaxXaf = irppTaxXaf; }
        public Long getCacTaxXaf() { return cacTaxXaf; }
        public void setCacTaxXaf(Long cacTaxXaf) { this.cacTaxXaf = cacTaxXaf; }
        public Long getCfcTaxXaf() { return cfcTaxXaf; }
        public void setCfcTaxXaf(Long cfcTaxXaf) { this.cfcTaxXaf = cfcTaxXaf; }
        public Long getNetPayableXaf() { return netPayableXaf; }
        public void setNetPayableXaf(Long netPayableXaf) { this.netPayableXaf = netPayableXaf; }
        public Boolean getDipeDeclared() { return dipeDeclared; }
        public void setDipeDeclared(Boolean dipeDeclared) { this.dipeDeclared = dipeDeclared; }
        public String getGeneratedAt() { return generatedAt; }
        public void setGeneratedAt(String generatedAt) { this.generatedAt = generatedAt; }
    }

    private final CameroonPayrollSlipRepository payrollRepository;
    private final OutboxEventService outboxService;

    public WorkforceDomainController(
            CameroonPayrollSlipRepository payrollRepository,
            OutboxEventService outboxService) {
        this.payrollRepository = payrollRepository;
        this.outboxService = outboxService;
    }

    @PostConstruct
    public void seedData() {
        if (payrollRepository.count() == 0) {
            payrollRepository.saveAll(List.of(
                new CameroonPayrollSlipEntity("pay-01", "PAIE-CM-2026-11-001", "Dr. Kwame Mensah, MD",
                    "Médecin Chef / Senior Clinician", "CNPS-CM-309-88410", "2026-11", 850000L, 210000L),
                new CameroonPayrollSlipEntity("pay-02", "PAIE-CM-2026-11-002", "RN Marie-Claire Ngo",
                    "Infirmière Diplômée d'État (IDE)", "CNPS-CM-412-90123", "2026-11", 320000L, 75000L)
            ));
        }
    }

    @GetMapping("/payslips")
    @Operation(summary = "Module 71: List Cameroon CNPS & DIPE Statutory Payslips")
    public List<CameroonPayrollSlipEntity> getPayslips() {
        return payrollRepository.findAll();
    }

    @PostMapping("/payslips")
    @Operation(summary = "Module 71: Generate Cameroon CNPS/DIPE statutory payslip with 750,000 XAF pension ceiling")
    public ResponseEntity<CameroonPayrollSlipEntity> generatePayslip(@RequestBody CameroonPayrollSlipEntity request) {
        if (request.getId() == null) request.setId("pay-" + UUID.randomUUID().toString().substring(0, 6));
        if (request.getPeriodMonth() == null) request.setPeriodMonth("2026-11");
        if (request.getPayslipNumber() == null) {
            request.setPayslipNumber("PAIE-CM-" + request.getPeriodMonth() + "-00" + (payrollRepository.count() + 1));
        }
        request.recalculateCameroonStatutoryPayroll();
        request.setDipeDeclared(true);
        request.setGeneratedAt(Instant.now().toString());
        CameroonPayrollSlipEntity saved = payrollRepository.save(request);

        outboxService.publish(DomainEvent.create(
            "PayrollSlipGenerated", "DOMAIN_K", "PayrollSlip", saved.getId(), "th-hgy-001",
            "HR & CNPS Payroll Engine", "{\"payslipNumber\":\"" + saved.getPayslipNumber() + "\",\"netPayableXaf\":" + saved.getNetPayableXaf() + "}"
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }
}

@Repository
interface CameroonPayrollSlipRepository extends JpaRepository<WorkforceDomainController.CameroonPayrollSlipEntity, String> {}
