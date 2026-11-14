package com.opeshealth.mobileclinic.domains.quality_governance;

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
 * Domain L: Quality, Safety, Governance & Legal (Modules 75–80, 99)
 * - 75: Infection Prevention & Control (HAI tracking, isolation alerts)
 * - 76: Incident, Risk & Quality Management (RCA, CAPA, JCI/MINSANTE accreditation)
 * - 77: ★ Committees, Policies & Document Control
 * - 78: Medical-Legal & Release of Information (ROI, police case documentation)
 * - 79: ★ Health Information Management (Medical Records retention)
 * - 80: ★ Patient Relations, Social Work & Chaplaincy
 * - 99: ★ Pharmacovigilance & Medical Device Vigilance (ADR Naranjo causality assessment, DPML reporting)
 * - Section 2.37: Change Requests (Additive-Only Governance)
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.legacy.enabled", havingValue = "true", matchIfMissing = true)
@RestController
@RequestMapping("/api/v1/domain-l")
@CrossOrigin(origins = "*")
@Tag(name = "Domain L — Quality, IPC, Pharmacovigilance (#99) & Change Requests (Modules 75–80, 99)")
public class QualityGovernanceDomainController {

    @Entity
    @Table(name = "dom_l_pharmacovigilance_adr")
    public static class PharmacovigilanceAdrEntity {
        @Id
        private String id;
        private String reportCode;
        private String patientId;
        private String suspectedMedicationOrDevice;
        private String reactionDescription;
        private String naranjoCausalityScore; // DEFINITE, PROBABLE, POSSIBLE, DOUBTFUL
        private String dpmlSubmissionStatus; // SUBMITTED_TO_DPML_MINSANTE, UNDER_REVIEW
        private String reportedAt;

        public PharmacovigilanceAdrEntity() {}

        public PharmacovigilanceAdrEntity(String id, String reportCode, String patientId,
                                          String suspectedMedicationOrDevice, String reactionDescription,
                                          String naranjoCausalityScore, String dpmlSubmissionStatus) {
            this.id = id;
            this.reportCode = reportCode;
            this.patientId = patientId;
            this.suspectedMedicationOrDevice = suspectedMedicationOrDevice;
            this.reactionDescription = reactionDescription;
            this.naranjoCausalityScore = naranjoCausalityScore;
            this.dpmlSubmissionStatus = dpmlSubmissionStatus;
            this.reportedAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getReportCode() { return reportCode; }
        public void setReportCode(String reportCode) { this.reportCode = reportCode; }
        public String getPatientId() { return patientId; }
        public void setPatientId(String patientId) { this.patientId = patientId; }
        public String getSuspectedMedicationOrDevice() { return suspectedMedicationOrDevice; }
        public void setSuspectedMedicationOrDevice(String suspectedMedicationOrDevice) { this.suspectedMedicationOrDevice = suspectedMedicationOrDevice; }
        public String getReactionDescription() { return reactionDescription; }
        public void setReactionDescription(String reactionDescription) { this.reactionDescription = reactionDescription; }
        public String getNaranjoCausalityScore() { return naranjoCausalityScore; }
        public void setNaranjoCausalityScore(String naranjoCausalityScore) { this.naranjoCausalityScore = naranjoCausalityScore; }
        public String getDpmlSubmissionStatus() { return dpmlSubmissionStatus; }
        public void setDpmlSubmissionStatus(String dpmlSubmissionStatus) { this.dpmlSubmissionStatus = dpmlSubmissionStatus; }
        public String getReportedAt() { return reportedAt; }
        public void setReportedAt(String reportedAt) { this.reportedAt = reportedAt; }
    }

    @Entity
    @Table(name = "dom_l_change_requests")
    public static class GovernanceChangeRequestEntity {
        @Id
        private String id;
        private String crNumber;
        private String wavePhase;
        private String title;
        private String additiveSafetyCheck;
        private String rollbackPlan;
        private String deployedAt;

        public GovernanceChangeRequestEntity() {}

        public GovernanceChangeRequestEntity(String id, String crNumber, String wavePhase,
                                             String title, String additiveSafetyCheck, String rollbackPlan) {
            this.id = id;
            this.crNumber = crNumber;
            this.wavePhase = wavePhase;
            this.title = title;
            this.additiveSafetyCheck = additiveSafetyCheck;
            this.rollbackPlan = rollbackPlan;
            this.deployedAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getCrNumber() { return crNumber; }
        public void setCrNumber(String crNumber) { this.crNumber = crNumber; }
        public String getWavePhase() { return wavePhase; }
        public void setWavePhase(String wavePhase) { this.wavePhase = wavePhase; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public String getAdditiveSafetyCheck() { return additiveSafetyCheck; }
        public void setAdditiveSafetyCheck(String additiveSafetyCheck) { this.additiveSafetyCheck = additiveSafetyCheck; }
        public String getRollbackPlan() { return rollbackPlan; }
        public void setRollbackPlan(String rollbackPlan) { this.rollbackPlan = rollbackPlan; }
        public String getDeployedAt() { return deployedAt; }
        public void setDeployedAt(String deployedAt) { this.deployedAt = deployedAt; }
    }

    private final PharmacovigilanceAdrRepository adrRepository;
    private final GovernanceChangeRequestRepository crRepository;

    public QualityGovernanceDomainController(
            PharmacovigilanceAdrRepository adrRepository,
            GovernanceChangeRequestRepository crRepository) {
        this.adrRepository = adrRepository;
        this.crRepository = crRepository;
    }

    @PostConstruct
    public void seedData() {
        if (adrRepository.count() == 0) {
            adrRepository.save(new PharmacovigilanceAdrEntity(
                "adr-01", "PV-DPML-2026-041", "p-101", "Penicillin G Benzathine",
                "Generalized urticarial rash within 30 minutes of administration",
                "PROBABLE (Score 7)", "SUBMITTED_TO_DPML_MINSANTE"
            ));
        }
        if (crRepository.count() == 0) {
            crRepository.saveAll(List.of(
                new GovernanceChangeRequestEntity("cr-01", "CR-2026-WAVE-001", "Wave 1",
                    "Deploy Terminology (#90), Versioned Form Builder (#91), Bilingual Notifications (#92), CNPS Payroll (#71) & Prise en Charge (#52)",
                    "VERIFIED_ADDITIVE_ONLY", "Feature flag toggle per tenant; zero destructive DDL"),
                new GovernanceChangeRequestEntity("cr-02", "CR-2026-WAVE-002", "Wave 2 & Part 7 Java",
                    "Deploy Spring Boot 3 Modular Monolith (15 Bounded Contexts A–O) with ArchUnit boundary verification & OpenAPI 3",
                    "VERIFIED_ADDITIVE_ONLY", "Fallback to local SQLite offline engine if backend unreachable")
            ));
        }
    }

    @GetMapping("/pharmacovigilance")
    @Operation(summary = "Module 99: List Pharmacovigilance ADR & Medical Device Vigilance reports")
    public List<PharmacovigilanceAdrEntity> getPharmacovigilanceReports() {
        return adrRepository.findAll();
    }

    @PostMapping("/pharmacovigilance")
    @Operation(summary = "Module 99: Submit new ADR / Device Vigilance incident to DPML MINSANTE")
    public ResponseEntity<PharmacovigilanceAdrEntity> submitAdr(@RequestBody PharmacovigilanceAdrEntity adr) {
        if (adr.getId() == null) adr.setId("adr-" + UUID.randomUUID().toString().substring(0, 6));
        if (adr.getReportCode() == null) adr.setReportCode("PV-DPML-2026-0" + (41 + adrRepository.count() + 1));
        adr.setReportedAt(Instant.now().toString());
        return ResponseEntity.status(HttpStatus.CREATED).body(adrRepository.save(adr));
    }

    @GetMapping("/change-requests")
    @Operation(summary = "Section 2.37: List Additive-Only Governance Change Requests")
    public List<GovernanceChangeRequestEntity> getChangeRequests() {
        return crRepository.findAll();
    }
}

@Repository
interface PharmacovigilanceAdrRepository extends JpaRepository<QualityGovernanceDomainController.PharmacovigilanceAdrEntity, String> {}

@Repository
interface GovernanceChangeRequestRepository extends JpaRepository<QualityGovernanceDomainController.GovernanceChangeRequestEntity, String> {}
