package com.opeshealth.mobileclinic.domains.outpatient_care;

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
 * Domain B: Outpatient Clinical Care (Modules 5, 6, 7, 100)
 * - Module 5: Clinical Documentation & Charting (EMR) — SOAP notes, vitals, ICD-10 diagnoses
 * - Module 6: ★ Clinician Workspace & Task Inbox — Results to sign, resident co-signatures, verbal order sign-off
 * - Module 7: Referral & Care Coordination — Closed-loop referrals & counter-referrals across Cameroon health pyramid
 * - Module 100: ★ Clinical Photography & Media Management — Consent-linked wound/lesion media tracking
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.legacy.enabled", havingValue = "true", matchIfMissing = true)
@RestController
@RequestMapping("/api/v1/domain-b")
@CrossOrigin(origins = "*")
@Tag(name = "Domain B — Outpatient Clinical Care (Modules 5, 6, 7, 100)")
public class OutpatientCareDomainController {

    @Entity
    @Table(name = "dom_b_encounters")
    public static class ClinicalEncounterEntity {
        @Id
        private String id;
        private String patientId;
        private String patientName;
        private String clinicianName;
        private String clinicianRole;
        @Column(columnDefinition = "TEXT")
        private String chiefComplaint;
        @Column(columnDefinition = "TEXT")
        private String soapNotes;
        private String primaryDiagnosis;
        private String icd10Code;
        private String treatmentPlan;
        private String createdAt;

        public ClinicalEncounterEntity() {}

        public ClinicalEncounterEntity(String id, String patientId, String patientName, String clinicianName,
                                       String clinicianRole, String chiefComplaint, String soapNotes,
                                       String primaryDiagnosis, String icd10Code, String treatmentPlan) {
            this.id = id;
            this.patientId = patientId;
            this.patientName = patientName;
            this.clinicianName = clinicianName;
            this.clinicianRole = clinicianRole;
            this.chiefComplaint = chiefComplaint;
            this.soapNotes = soapNotes;
            this.primaryDiagnosis = primaryDiagnosis;
            this.icd10Code = icd10Code;
            this.treatmentPlan = treatmentPlan;
            this.createdAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getPatientId() { return patientId; }
        public void setPatientId(String patientId) { this.patientId = patientId; }
        public String getPatientName() { return patientName; }
        public void setPatientName(String patientName) { this.patientName = patientName; }
        public String getClinicianName() { return clinicianName; }
        public void setClinicianName(String clinicianName) { this.clinicianName = clinicianName; }
        public String getClinicianRole() { return clinicianRole; }
        public void setClinicianRole(String clinicianRole) { this.clinicianRole = clinicianRole; }
        public String getChiefComplaint() { return chiefComplaint; }
        public void setChiefComplaint(String chiefComplaint) { this.chiefComplaint = chiefComplaint; }
        public String getSoapNotes() { return soapNotes; }
        public void setSoapNotes(String soapNotes) { this.soapNotes = soapNotes; }
        public String getPrimaryDiagnosis() { return primaryDiagnosis; }
        public void setPrimaryDiagnosis(String primaryDiagnosis) { this.primaryDiagnosis = primaryDiagnosis; }
        public String getIcd10Code() { return icd10Code; }
        public void setIcd10Code(String icd10Code) { this.icd10Code = icd10Code; }
        public String getTreatmentPlan() { return treatmentPlan; }
        public void setTreatmentPlan(String treatmentPlan) { this.treatmentPlan = treatmentPlan; }
        public String getCreatedAt() { return createdAt; }
        public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
    }

    @Entity
    @Table(name = "dom_b_clinician_tasks")
    public static class ClinicianInboxTaskEntity {
        @Id
        private String id;
        private String taskType; // RESULT_SIGN_OFF, RESIDENT_COSIGN, VERBAL_ORDER, SHIFT_HANDOFF
        private String priority; // CRITICAL, HIGH, ROUTINE
        private String patientId;
        private String patientName;
        private String assignedClinician;
        private String summary;
        private String status; // PENDING, SIGNED, ESCALATED
        private String signedBy;
        private String signedAt;
        private String createdAt;

        public ClinicianInboxTaskEntity() {}

        public ClinicianInboxTaskEntity(String id, String taskType, String priority, String patientId,
                                        String patientName, String assignedClinician, String summary, String status) {
            this.id = id;
            this.taskType = taskType;
            this.priority = priority;
            this.patientId = patientId;
            this.patientName = patientName;
            this.assignedClinician = assignedClinician;
            this.summary = summary;
            this.status = status;
            this.createdAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getTaskType() { return taskType; }
        public void setTaskType(String taskType) { this.taskType = taskType; }
        public String getPriority() { return priority; }
        public void setPriority(String priority) { this.priority = priority; }
        public String getPatientId() { return patientId; }
        public void setPatientId(String patientId) { this.patientId = patientId; }
        public String getPatientName() { return patientName; }
        public void setPatientName(String patientName) { this.patientName = patientName; }
        public String getAssignedClinician() { return assignedClinician; }
        public void setAssignedClinician(String assignedClinician) { this.assignedClinician = assignedClinician; }
        public String getSummary() { return summary; }
        public void setSummary(String summary) { this.summary = summary; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getSignedBy() { return signedBy; }
        public void setSignedBy(String signedBy) { this.signedBy = signedBy; }
        public String getSignedAt() { return signedAt; }
        public void setSignedAt(String signedAt) { this.signedAt = signedAt; }
        public String getCreatedAt() { return createdAt; }
        public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
    }

    @Entity
    @Table(name = "dom_b_referrals")
    public static class PyramidReferralEntity {
        @Id
        private String id;
        private String referralCode;
        private String patientId;
        private String patientName;
        private String originFacility;
        private String originTier; // CSI, CMA, District, Regional, Central
        private String destinationFacility;
        private String destinationTier;
        private String clinicalReason;
        private String counterReferralSummary;
        private String status; // SENT, ACCEPTED, COUNTER_REFERRED

        public PyramidReferralEntity() {}

        public PyramidReferralEntity(String id, String referralCode, String patientId, String patientName,
                                     String originFacility, String originTier, String destinationFacility,
                                     String destinationTier, String clinicalReason, String status) {
            this.id = id;
            this.referralCode = referralCode;
            this.patientId = patientId;
            this.patientName = patientName;
            this.originFacility = originFacility;
            this.originTier = originTier;
            this.destinationFacility = destinationFacility;
            this.destinationTier = destinationTier;
            this.clinicalReason = clinicalReason;
            this.status = status;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getReferralCode() { return referralCode; }
        public void setReferralCode(String referralCode) { this.referralCode = referralCode; }
        public String getPatientId() { return patientId; }
        public void setPatientId(String patientId) { this.patientId = patientId; }
        public String getPatientName() { return patientName; }
        public void setPatientName(String patientName) { this.patientName = patientName; }
        public String getOriginFacility() { return originFacility; }
        public void setOriginFacility(String originFacility) { this.originFacility = originFacility; }
        public String getOriginTier() { return originTier; }
        public void setOriginTier(String originTier) { this.originTier = originTier; }
        public String getDestinationFacility() { return destinationFacility; }
        public void setDestinationFacility(String destinationFacility) { this.destinationFacility = destinationFacility; }
        public String getDestinationTier() { return destinationTier; }
        public void setDestinationTier(String destinationTier) { this.destinationTier = destinationTier; }
        public String getClinicalReason() { return clinicalReason; }
        public void setClinicalReason(String clinicalReason) { this.clinicalReason = clinicalReason; }
        public String getCounterReferralSummary() { return counterReferralSummary; }
        public void setCounterReferralSummary(String counterReferralSummary) { this.counterReferralSummary = counterReferralSummary; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }

    private final ClinicalEncounterRepository encounterRepository;
    private final ClinicianInboxTaskRepository taskRepository;
    private final PyramidReferralRepository referralRepository;
    private final OutboxEventService outboxService;

    public OutpatientCareDomainController(
            ClinicalEncounterRepository encounterRepository,
            ClinicianInboxTaskRepository taskRepository,
            PyramidReferralRepository referralRepository,
            OutboxEventService outboxService) {
        this.encounterRepository = encounterRepository;
        this.taskRepository = taskRepository;
        this.referralRepository = referralRepository;
        this.outboxService = outboxService;
    }

    @PostConstruct
    public void seedData() {
        if (encounterRepository.count() == 0) {
            encounterRepository.saveAll(List.of(
                new ClinicalEncounterEntity("enc-101", "p-101", "Maria Elena Santos", "Dr. Kwame Mensah, MD",
                    "doctor", "Severe headache, visual blurring, BP 168/104 mmHg",
                    "S: Throbbing occipital headache x 2 days. O: BP 168/104, HR 88. A: Uncontrolled Stage 2 Hypertension. P: Amlodipine 10mg OD + Losartan 50mg OD.",
                    "Essential (primary) hypertension", "I10", "Amlodipine 10mg + Low-sodium diet + Recheck in 7 days"),
                new ClinicalEncounterEntity("enc-102", "p-103", "Amara Kante", "Dr. Kwame Mensah, MD",
                    "doctor", "High fever 39.4C, chills, vomiting",
                    "S: Fever 48h. O: RDT HRP2 Positive, Hb 9.8 g/dL. A: Severe P. falciparum malaria. P: IV Artesunate 2.4mg/kg stat then 12h/24h.",
                    "Plasmodium falciparum malaria", "B50.9", "Artesunate IV protocol + Paracetamol")
            ));
        }
        if (taskRepository.count() == 0) {
            taskRepository.saveAll(List.of(
                new ClinicianInboxTaskEntity("tsk-01", "RESULT_SIGN_OFF", "CRITICAL", "p-103", "Amara Kante",
                    "Dr. Kwame Mensah, MD", "Critical Malaria Parasitemia (8.4% trophozoites) + Thick Smear review", "PENDING"),
                new ClinicianInboxTaskEntity("tsk-02", "RESIDENT_COSIGN", "HIGH", "p-101", "Maria Elena Santos",
                    "Dr. Kwame Mensah, MD", "Co-sign Resident Admission Order & Antihypertensive Titration", "PENDING"),
                new ClinicianInboxTaskEntity("tsk-03", "VERBAL_ORDER", "HIGH", "p-104", "Samuel Osei",
                    "Dr. Kwame Mensah, MD", "Co-sign telephone order for IV Morphine 4mg stat in ED Bay 2", "PENDING")
            ));
        }
        if (referralRepository.count() == 0) {
            referralRepository.save(new PyramidReferralEntity(
                "ref-01", "REF-CMR-2026-019", "p-101", "Maria Elena Santos",
                "CSI de Bonassama", "CSI", "Hôpital Général de Douala", "Central Hospital",
                "Refractory hypertensive urgency requiring cardiology workup", "ACCEPTED"
            ));
        }
    }

    @GetMapping("/encounters")
    @Operation(summary = "Module 5: List clinical SOAP encounters")
    public List<ClinicalEncounterEntity> getEncounters() {
        return encounterRepository.findAll();
    }

    @PostMapping("/encounters")
    @Operation(summary = "Module 5: Create clinical SOAP encounter & publish EncounterRecorded event")
    public ResponseEntity<ClinicalEncounterEntity> createEncounter(@RequestBody ClinicalEncounterEntity encounter) {
        if (encounter.getId() == null) encounter.setId("enc-" + UUID.randomUUID().toString().substring(0, 6));
        encounter.setCreatedAt(Instant.now().toString());
        ClinicalEncounterEntity saved = encounterRepository.save(encounter);
        outboxService.publish(DomainEvent.create(
            "EncounterRecorded", "DOMAIN_B", "Encounter", saved.getId(), "th-hgy-001",
            saved.getClinicianName(), "{\"icd10\":\"" + saved.getIcd10Code() + "\"}"
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/inbox-tasks")
    @Operation(summary = "Module 6: Clinician Workspace & Task Inbox (Results to sign, resident co-signatures, verbal orders)")
    public List<ClinicianInboxTaskEntity> getInboxTasks(@RequestParam(required = false) String status) {
        if (status == null || status.isBlank()) return taskRepository.findAll();
        return taskRepository.findAll().stream().filter(t -> status.equalsIgnoreCase(t.getStatus())).toList();
    }

    @PostMapping("/inbox-tasks/{taskId}/sign")
    @Operation(summary = "Module 6: Sign off / co-sign a clinician inbox item")
    public ResponseEntity<ClinicianInboxTaskEntity> signInboxTask(
            @PathVariable String taskId,
            @RequestParam(defaultValue = "Dr. Kwame Mensah, MD") String signedBy) {
        return taskRepository.findById(taskId)
            .map(task -> {
                task.setStatus("SIGNED");
                task.setSignedBy(signedBy);
                task.setSignedAt(Instant.now().toString());
                ClinicianInboxTaskEntity saved = taskRepository.save(task);
                outboxService.publish(DomainEvent.create(
                    "ClinicianTaskSigned", "DOMAIN_B", "ClinicianTask", saved.getId(),
                    "th-hgy-001", signedBy, "{\"taskType\":\"" + saved.getTaskType() + "\"}"
                ));
                return ResponseEntity.ok(saved);
            })
            .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/referrals")
    @Operation(summary = "Module 7: Closed-loop referrals & counter-referrals across Cameroon health pyramid")
    public List<PyramidReferralEntity> getReferrals() {
        return referralRepository.findAll();
    }

    @PostMapping("/referrals")
    @Operation(summary = "Module 7: Create referral or counter-referral")
    public ResponseEntity<PyramidReferralEntity> createReferral(@RequestBody PyramidReferralEntity referral) {
        if (referral.getId() == null) referral.setId("ref-" + UUID.randomUUID().toString().substring(0, 6));
        if (referral.getReferralCode() == null) referral.setReferralCode("REF-CMR-2026-" + (100 + referralRepository.count() + 1));
        if (referral.getStatus() == null) referral.setStatus("SENT");
        return ResponseEntity.status(HttpStatus.CREATED).body(referralRepository.save(referral));
    }
}

@Repository
interface ClinicalEncounterRepository extends JpaRepository<OutpatientCareDomainController.ClinicalEncounterEntity, String> {}

@Repository
interface ClinicianInboxTaskRepository extends JpaRepository<OutpatientCareDomainController.ClinicianInboxTaskEntity, String> {}

@Repository
interface PyramidReferralRepository extends JpaRepository<OutpatientCareDomainController.PyramidReferralEntity, String> {}
