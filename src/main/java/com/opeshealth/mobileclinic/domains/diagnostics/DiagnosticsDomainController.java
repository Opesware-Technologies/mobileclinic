package com.opeshealth.mobileclinic.domains.diagnostics;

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
 * Domain D: Diagnostics & Ancillary Services (Modules 12, 13, 14, 15, 16, 17)
 * - Module 12: Laboratory Information System (LIS) — Barcode specimen tracking, HL7/ASTM auto-validation, Westgard QC
 * - Module 13: ★ Anatomic Pathology & Cytology — Biopsy grossing, slide tracking, synoptic cancer reports
 * - Module 14: Radiology (RIS) & PACS — DICOM study links, radiation dose tracking, MRI safety screening
 * - Module 15: ★ Procedure & Functional Diagnostics — ECG, Echo, Spirometry, Endoscopy reports
 * - Module 16: Pharmacy Management — Outpatient & inpatient unit-dose dispensing, narcotics register
 * - Module 17: Blood Bank & Transfusion — Donor screening, ABO/Rh typing, cross-match, bag traceability, reaction alerts
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.legacy.enabled", havingValue = "true", matchIfMissing = true)
@RestController
@RequestMapping("/api/v1/domain-d")
@CrossOrigin(origins = "*")
@Tag(name = "Domain D — Diagnostics, LIS, RIS/PACS, Pharmacy & Blood Bank (Modules 12–17)")
public class DiagnosticsDomainController {

    @Entity
    @Table(name = "dom_d_lab_specimens")
    public static class LabSpecimenEntity {
        @Id
        private String id;
        private String barcodeAccession;
        private String patientId;
        private String patientName;
        private String testPanel;
        private String loincCode;
        private String resultValue;
        private String westgardQcStatus; // PASS_1_2S, REJECT_1_3S
        private Boolean criticalFlag;
        private String status; // COLLECTED, IN_ANALYSER, VERIFIED

        public LabSpecimenEntity() {}

        public LabSpecimenEntity(String id, String barcodeAccession, String patientId, String patientName,
                                 String testPanel, String loincCode, String resultValue,
                                 String westgardQcStatus, Boolean criticalFlag, String status) {
            this.id = id;
            this.barcodeAccession = barcodeAccession;
            this.patientId = patientId;
            this.patientName = patientName;
            this.testPanel = testPanel;
            this.loincCode = loincCode;
            this.resultValue = resultValue;
            this.westgardQcStatus = westgardQcStatus;
            this.criticalFlag = criticalFlag;
            this.status = status;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getBarcodeAccession() { return barcodeAccession; }
        public void setBarcodeAccession(String barcodeAccession) { this.barcodeAccession = barcodeAccession; }
        public String getPatientId() { return patientId; }
        public void setPatientId(String patientId) { this.patientId = patientId; }
        public String getPatientName() { return patientName; }
        public void setPatientName(String patientName) { this.patientName = patientName; }
        public String getTestPanel() { return testPanel; }
        public void setTestPanel(String testPanel) { this.testPanel = testPanel; }
        public String getLoincCode() { return loincCode; }
        public void setLoincCode(String loincCode) { this.loincCode = loincCode; }
        public String getResultValue() { return resultValue; }
        public void setResultValue(String resultValue) { this.resultValue = resultValue; }
        public String getWestgardQcStatus() { return westgardQcStatus; }
        public void setWestgardQcStatus(String westgardQcStatus) { this.westgardQcStatus = westgardQcStatus; }
        public Boolean getCriticalFlag() { return criticalFlag; }
        public void setCriticalFlag(Boolean criticalFlag) { this.criticalFlag = criticalFlag; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }

    @Entity
    @Table(name = "dom_d_blood_bank_units")
    public static class BloodBankUnitEntity {
        @Id
        private String id;
        private String bagSerialNumber;
        private String aboRhGroup; // O+, O-, A+, B+, AB+
        private String componentType; // PACKED_RBC, FRESH_FROZEN_PLASMA, PLATELETS, WHOLE_BLOOD
        private String donorScreeningStatus; // NEGATIVE_HIV_HBV_HCV_SYPHILIS_MALARIA
        private String crossMatchPatientId;
        private String crossMatchPatientName;
        private Double storageTempCelsius;
        private String status; // AVAILABLE_COLD_CHAIN, CROSS_MATCHED, TRANSFUSED, QUARANTINED
        private String transfusionReactionNote;
        private String updatedAt;

        public BloodBankUnitEntity() {}

        public BloodBankUnitEntity(String id, String bagSerialNumber, String aboRhGroup, String componentType,
                                   String donorScreeningStatus, String crossMatchPatientId, String crossMatchPatientName,
                                   Double storageTempCelsius, String status, String transfusionReactionNote) {
            this.id = id;
            this.bagSerialNumber = bagSerialNumber;
            this.aboRhGroup = aboRhGroup;
            this.componentType = componentType;
            this.donorScreeningStatus = donorScreeningStatus;
            this.crossMatchPatientId = crossMatchPatientId;
            this.crossMatchPatientName = crossMatchPatientName;
            this.storageTempCelsius = storageTempCelsius;
            this.status = status;
            this.transfusionReactionNote = transfusionReactionNote;
            this.updatedAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getBagSerialNumber() { return bagSerialNumber; }
        public void setBagSerialNumber(String bagSerialNumber) { this.bagSerialNumber = bagSerialNumber; }
        public String getAboRhGroup() { return aboRhGroup; }
        public void setAboRhGroup(String aboRhGroup) { this.aboRhGroup = aboRhGroup; }
        public String getComponentType() { return componentType; }
        public void setComponentType(String componentType) { this.componentType = componentType; }
        public String getDonorScreeningStatus() { return donorScreeningStatus; }
        public void setDonorScreeningStatus(String donorScreeningStatus) { this.donorScreeningStatus = donorScreeningStatus; }
        public String getCrossMatchPatientId() { return crossMatchPatientId; }
        public void setCrossMatchPatientId(String crossMatchPatientId) { this.crossMatchPatientId = crossMatchPatientId; }
        public String getCrossMatchPatientName() { return crossMatchPatientName; }
        public void setCrossMatchPatientName(String crossMatchPatientName) { this.crossMatchPatientName = crossMatchPatientName; }
        public Double getStorageTempCelsius() { return storageTempCelsius; }
        public void setStorageTempCelsius(Double storageTempCelsius) { this.storageTempCelsius = storageTempCelsius; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getTransfusionReactionNote() { return transfusionReactionNote; }
        public void setTransfusionReactionNote(String transfusionReactionNote) { this.transfusionReactionNote = transfusionReactionNote; }
        public String getUpdatedAt() { return updatedAt; }
        public void setUpdatedAt(String updatedAt) { this.updatedAt = updatedAt; }
    }

    private final LabSpecimenRepository labRepository;
    private final BloodBankUnitRepository bloodBankRepository;
    private final OutboxEventService outboxService;

    public DiagnosticsDomainController(
            LabSpecimenRepository labRepository,
            BloodBankUnitRepository bloodBankRepository,
            OutboxEventService outboxService) {
        this.labRepository = labRepository;
        this.bloodBankRepository = bloodBankRepository;
        this.outboxService = outboxService;
    }

    @PostConstruct
    public void seedData() {
        if (labRepository.count() == 0) {
            labRepository.saveAll(List.of(
                new LabSpecimenEntity("lab-01", "ACC-CM-2026-901", "p-103", "Amara Kante",
                    "Giemsa Thick & Thin Malaria Smear", "32700-7", "8.4% P. falciparum trophozoites",
                    "PASS_1_2S", true, "VERIFIED"),
                new LabSpecimenEntity("lab-02", "ACC-CM-2026-902", "p-102", "Jean-Luc Dubois",
                    "HbA1c Glycated Hemoglobin", "4548-4", "8.1%",
                    "PASS_1_2S", false, "VERIFIED")
            ));
        }
        if (bloodBankRepository.count() == 0) {
            bloodBankRepository.saveAll(List.of(
                new BloodBankUnitEntity("bb-01", "CNTS-CM-2026-O-POS-441", "O+", "PACKED_RBC",
                    "NEGATIVE_HIV_HBV_HCV_SYPHILIS_MALARIA", "p-103", "Amara Kante", 4.1,
                    "CROSS_MATCHED", "Compatible major & minor cross-match; no hemolysis"),
                new BloodBankUnitEntity("bb-02", "CNTS-CM-2026-O-NEG-112", "O-", "PACKED_RBC",
                    "NEGATIVE_HIV_HBV_HCV_SYPHILIS_MALARIA", null, null, 3.8,
                    "AVAILABLE_COLD_CHAIN", "Universal emergency trauma unit ready in Refrigerator #1"),
                new BloodBankUnitEntity("bb-03", "CNTS-CM-2026-A-POS-889", "A+", "FRESH_FROZEN_PLASMA",
                    "NEGATIVE_HIV_HBV_HCV_SYPHILIS_MALARIA", "p-101", "Maria Elena Santos", -22.5,
                    "AVAILABLE_COLD_CHAIN", "Frozen plasma verified")
            ));
        }
    }

    @GetMapping("/lab-specimens")
    @Operation(summary = "Module 12: List LIS specimens with Westgard QC and critical value flags")
    public List<LabSpecimenEntity> getLabSpecimens() {
        return labRepository.findAll();
    }

    @PostMapping("/lab-specimens")
    @Operation(summary = "Module 12: Verify lab result & publish ResultVerified event")
    public ResponseEntity<LabSpecimenEntity> verifyLabSpecimen(@RequestBody LabSpecimenEntity specimen) {
        if (specimen.getId() == null) specimen.setId("lab-" + UUID.randomUUID().toString().substring(0, 6));
        if (specimen.getBarcodeAccession() == null) specimen.setBarcodeAccession("ACC-CM-2026-" + (900 + labRepository.count() + 1));
        if (specimen.getStatus() == null) specimen.setStatus("VERIFIED");
        LabSpecimenEntity saved = labRepository.save(specimen);

        outboxService.publish(DomainEvent.create(
            "ResultVerified", "DOMAIN_D", "LabSpecimen", saved.getId(), "th-hgy-001",
            "LIS Auto-Validator", "{\"accession\":\"" + saved.getBarcodeAccession() + "\",\"critical\":" + saved.getCriticalFlag() + "}"
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/blood-bank")
    @Operation(summary = "Module 17: List Blood Bank inventory, cross-match status & cold-chain telemetry")
    public List<BloodBankUnitEntity> getBloodBankUnits() {
        return bloodBankRepository.findAll();
    }

    @PostMapping("/blood-bank/cross-match")
    @Operation(summary = "Module 17: Issue or cross-match blood bag for patient transfusion")
    public ResponseEntity<BloodBankUnitEntity> crossMatchUnit(@RequestBody BloodBankUnitEntity unit) {
        if (unit.getId() == null) unit.setId("bb-" + UUID.randomUUID().toString().substring(0, 6));
        unit.setUpdatedAt(Instant.now().toString());
        BloodBankUnitEntity saved = bloodBankRepository.save(unit);
        outboxService.publish(DomainEvent.create(
            "BloodUnitCrossMatched", "DOMAIN_D", "BloodUnit", saved.getId(), "th-hgy-001",
            "CNTS Blood Bank Technologist", "{\"bagSerial\":\"" + saved.getBagSerialNumber() + "\",\"group\":\"" + saved.getAboRhGroup() + "\"}"
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }
}

@Repository
interface LabSpecimenRepository extends JpaRepository<DiagnosticsDomainController.LabSpecimenEntity, String> {}

@Repository
interface BloodBankUnitRepository extends JpaRepository<DiagnosticsDomainController.BloodBankUnitEntity, String> {}
