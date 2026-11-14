package com.opeshealth.mobileclinic.domains.specialty_care;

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
 * Domain F: Specialty Clinical Modules (Modules 25–36)
 * - 25: Dental & Oral Health (Odontogram, periodontal chart)
 * - 26: Ophthalmology & Optometry (Visual acuity, IOP, refraction)
 * - 27: ★ ENT & Audiology (Audiogram, tympanometry)
 * - 28: Oncology, Chemotherapy & ★ Radiation Oncology (TNM staging, BSA dosing, fraction tracking)
 * - 29: Nephrology, Urology & Dialysis (HD/PD flow sheets, dry weight)
 * - 30: Cardiology & Cath Lab
 * - 31: Mental Health, Psychiatry & Addiction (PHQ-9, GAD-7)
 * - 32: Physiotherapy & Rehabilitation
 * - 33: Dermatology, Wound & Burn Care (TBSA % Lund-Browder)
 * - 34: ★ Fertility & Assisted Reproduction (IVF)
 * - 35: ★ Clinical Nutrition & Dietetics
 * - 36: ★ Pain, Palliative & Hospice Care
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.legacy.enabled", havingValue = "true", matchIfMissing = true)
@RestController
@RequestMapping("/api/v1/domain-f")
@CrossOrigin(origins = "*")
@Tag(name = "Domain F — Specialty Clinical Care (Modules 25–36)")
public class SpecialtyCareDomainController {

    @Entity
    @Table(name = "dom_f_specialty_records")
    public static class SpecialtyCareRecordEntity {
        @Id
        private String id;
        private Integer moduleNumber;
        private String specialtyDomain;
        private String patientId;
        private String patientName;
        private String clinicalScaleOrStaging; // e.g., TNM Stage IIB, Dialysis Dry Weight 68.5kg, PHQ-9 Score 14
        @Column(columnDefinition = "TEXT")
        private String structuredFindingsJson;
        private String specialistName;
        private String recordedAt;

        public SpecialtyCareRecordEntity() {}

        public SpecialtyCareRecordEntity(String id, Integer moduleNumber, String specialtyDomain,
                                         String patientId, String patientName, String clinicalScaleOrStaging,
                                         String structuredFindingsJson, String specialistName) {
            this.id = id;
            this.moduleNumber = moduleNumber;
            this.specialtyDomain = specialtyDomain;
            this.patientId = patientId;
            this.patientName = patientName;
            this.clinicalScaleOrStaging = clinicalScaleOrStaging;
            this.structuredFindingsJson = structuredFindingsJson;
            this.specialistName = specialistName;
            this.recordedAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public Integer getModuleNumber() { return moduleNumber; }
        public void setModuleNumber(Integer moduleNumber) { this.moduleNumber = moduleNumber; }
        public String getSpecialtyDomain() { return specialtyDomain; }
        public void setSpecialtyDomain(String specialtyDomain) { this.specialtyDomain = specialtyDomain; }
        public String getPatientId() { return patientId; }
        public void setPatientId(String patientId) { this.patientId = patientId; }
        public String getPatientName() { return patientName; }
        public void setPatientName(String patientName) { this.patientName = patientName; }
        public String getClinicalScaleOrStaging() { return clinicalScaleOrStaging; }
        public void setClinicalScaleOrStaging(String clinicalScaleOrStaging) { this.clinicalScaleOrStaging = clinicalScaleOrStaging; }
        public String getStructuredFindingsJson() { return structuredFindingsJson; }
        public void setStructuredFindingsJson(String structuredFindingsJson) { this.structuredFindingsJson = structuredFindingsJson; }
        public String getSpecialistName() { return specialistName; }
        public void setSpecialistName(String specialistName) { this.specialistName = specialistName; }
        public String getRecordedAt() { return recordedAt; }
        public void setRecordedAt(String recordedAt) { this.recordedAt = recordedAt; }
    }

    private final SpecialtyCareRecordRepository repository;

    public SpecialtyCareDomainController(SpecialtyCareRecordRepository repository) {
        this.repository = repository;
    }

    @PostConstruct
    public void seedData() {
        if (repository.count() == 0) {
            repository.saveAll(List.of(
                new SpecialtyCareRecordEntity("spec-29", 29, "Nephrology & Hemodialysis", "p-102", "Jean-Luc Dubois",
                    "Dry Weight: 74.2 kg | UF Goal: 2,200 mL | AV Fistula Left Radiocephalic",
                    "{\"sessionHours\":4,\"bloodFlowMlMin\":300,\"dialysateFlowMlMin\":500,\"ktv\":1.42}", "Dr. Samuel Mbarga (Nephrologist)"),
                new SpecialtyCareRecordEntity("spec-28", 28, "Oncology & Radiotherapy", "p-101", "Maria Elena Santos",
                    "TNM cT2N1M0 | BSA: 1.78 m2 | Fraction 12 of 25 (24 Gy delivered)",
                    "{\"regimen\":\"AC-T\",\"cycle\":3,\"ecogPerformance\":1}", "Prof. Solange Ewane (Oncologist)"),
                new SpecialtyCareRecordEntity("spec-25", 25, "Dental & Odontogram", "p-104", "Samuel Osei",
                    "FDI Tooth #36 & #46 Molar Caries | CPITN Periodontal Score 2",
                    "{\"odontogramTeeth\":[\"36-MOD-Composite\",\"46-Endo-Crown\"]}", "Dr. Patrick Ndjock (DDS)")
            ));
        }
    }

    @GetMapping("/records")
    @Operation(summary = "Modules 25–36: List specialty clinical records across Dental, Ophthalmology, ENT, Oncology, Dialysis, Mental Health & IVF")
    public List<SpecialtyCareRecordEntity> getRecords(@RequestParam(required = false) Integer moduleNumber) {
        if (moduleNumber == null) return repository.findAll();
        return repository.findAll().stream().filter(r -> moduleNumber.equals(r.getModuleNumber())).toList();
    }

    @PostMapping("/records")
    @Operation(summary = "Modules 25–36: Save specialty clinical assessment or flowsheet")
    public ResponseEntity<SpecialtyCareRecordEntity> createRecord(@RequestBody SpecialtyCareRecordEntity record) {
        if (record.getId() == null) record.setId("spec-" + UUID.randomUUID().toString().substring(0, 6));
        record.setRecordedAt(Instant.now().toString());
        return ResponseEntity.status(HttpStatus.CREATED).body(repository.save(record));
    }
}

@Repository
interface SpecialtyCareRecordRepository extends JpaRepository<SpecialtyCareDomainController.SpecialtyCareRecordEntity, String> {}
