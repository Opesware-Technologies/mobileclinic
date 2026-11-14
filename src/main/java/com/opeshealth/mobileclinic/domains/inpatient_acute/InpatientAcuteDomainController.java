package com.opeshealth.mobileclinic.domains.inpatient_acute;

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
 * Domain E: Inpatient, Acute & Procedural Care (Modules 18, 19, 20, 21, 22, 23, 24)
 * - Module 18: Admission, Discharge & Transfer (ADT) — Real-time bed board & discharge financial clearance
 * - Module 19: Nursing Station & eMAR — Barcode eMAR, SBAR handover, NEWS2 early warning score
 * - Module 20: Emergency Department — 5-level triage acuity, live ED bay tracking board, Code Blue log
 * - Module 21: ★ Critical Care (ICU/HDU) & Tele-ICU — Hourly ICU flow sheet, SOFA/APACHE II, ventilator telemetry
 * - Module 22: Operating Theatre, Anaesthesia & Surgery — WHO Surgical Safety Checklist, ASA score, Aldrete PACU
 * - Module 23: Maternity, Obstetrics & Gynaecology — Partograph, ANC, PMTCT HIV prevention
 * - Module 24: Paediatrics, Neonatology & ★ NICU — NICU incubator flow sheet, phototherapy, Kangaroo Mother Care
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.legacy.enabled", havingValue = "true", matchIfMissing = true)
@RestController
@RequestMapping("/api/v1/domain-e")
@CrossOrigin(origins = "*")
@Tag(name = "Domain E — Inpatient, ED, ICU/NICU & Operating Theatre (Modules 18–24)")
public class InpatientAcuteDomainController {

    @Entity
    @Table(name = "dom_e_ed_bays")
    public static class EmergencyBayEntity {
        @Id
        private String id;
        private String bayCode;
        private String patientId;
        private String patientName;
        private Integer acuityLevel; // 1 (Resuscitation) to 5 (Non-urgent)
        private Integer news2Score;
        private String chiefComplaint;
        private String assignedNurse;
        private Boolean codeBlueActive;
        private String status; // OCCUPIED, RESUSCITATION, READY_FOR_TRANSFER
        private String updatedAt;

        public EmergencyBayEntity() {}

        public EmergencyBayEntity(String id, String bayCode, String patientId, String patientName,
                                  Integer acuityLevel, Integer news2Score, String chiefComplaint,
                                  String assignedNurse, Boolean codeBlueActive, String status) {
            this.id = id;
            this.bayCode = bayCode;
            this.patientId = patientId;
            this.patientName = patientName;
            this.acuityLevel = acuityLevel;
            this.news2Score = news2Score;
            this.chiefComplaint = chiefComplaint;
            this.assignedNurse = assignedNurse;
            this.codeBlueActive = codeBlueActive;
            this.status = status;
            this.updatedAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getBayCode() { return bayCode; }
        public void setBayCode(String bayCode) { this.bayCode = bayCode; }
        public String getPatientId() { return patientId; }
        public void setPatientId(String patientId) { this.patientId = patientId; }
        public String getPatientName() { return patientName; }
        public void setPatientName(String patientName) { this.patientName = patientName; }
        public Integer getAcuityLevel() { return acuityLevel; }
        public void setAcuityLevel(Integer acuityLevel) { this.acuityLevel = acuityLevel; }
        public Integer getNews2Score() { return news2Score; }
        public void setNews2Score(Integer news2Score) { this.news2Score = news2Score; }
        public String getChiefComplaint() { return chiefComplaint; }
        public void setChiefComplaint(String chiefComplaint) { this.chiefComplaint = chiefComplaint; }
        public String getAssignedNurse() { return assignedNurse; }
        public void setAssignedNurse(String assignedNurse) { this.assignedNurse = assignedNurse; }
        public Boolean getCodeBlueActive() { return codeBlueActive; }
        public void setCodeBlueActive(Boolean codeBlueActive) { this.codeBlueActive = codeBlueActive; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getUpdatedAt() { return updatedAt; }
        public void setUpdatedAt(String updatedAt) { this.updatedAt = updatedAt; }
    }

    @Entity
    @Table(name = "dom_e_icu_flowsheets")
    public static class IcuNicuFlowsheetEntity {
        @Id
        private String id;
        private String unitType; // ICU, HDU, NICU
        private String bedCode;
        private String patientId;
        private String patientName;
        private Integer sofaScore;
        private Integer apacheIiScore;
        private String ventilatorMode; // SIMV, CPAP, HFNC, ROOM_AIR
        private Integer fio2Pct;
        private Double peepCmH2o;
        private Boolean nicuPhototherapyActive;
        private Boolean kangarooMotherCare;
        private Integer fluidBalanceMl24h;
        private String recordedAt;

        public IcuNicuFlowsheetEntity() {}

        public IcuNicuFlowsheetEntity(String id, String unitType, String bedCode, String patientId, String patientName,
                                      Integer sofaScore, Integer apacheIiScore, String ventilatorMode,
                                      Integer fio2Pct, Double peepCmH2o, Boolean nicuPhototherapyActive,
                                      Boolean kangarooMotherCare, Integer fluidBalanceMl24h) {
            this.id = id;
            this.unitType = unitType;
            this.bedCode = bedCode;
            this.patientId = patientId;
            this.patientName = patientName;
            this.sofaScore = sofaScore;
            this.apacheIiScore = apacheIiScore;
            this.ventilatorMode = ventilatorMode;
            this.fio2Pct = fio2Pct;
            this.peepCmH2o = peepCmH2o;
            this.nicuPhototherapyActive = nicuPhototherapyActive;
            this.kangarooMotherCare = kangarooMotherCare;
            this.fluidBalanceMl24h = fluidBalanceMl24h;
            this.recordedAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getUnitType() { return unitType; }
        public void setUnitType(String unitType) { this.unitType = unitType; }
        public String getBedCode() { return bedCode; }
        public void setBedCode(String bedCode) { this.bedCode = bedCode; }
        public String getPatientId() { return patientId; }
        public void setPatientId(String patientId) { this.patientId = patientId; }
        public String getPatientName() { return patientName; }
        public void setPatientName(String patientName) { this.patientName = patientName; }
        public Integer getSofaScore() { return sofaScore; }
        public void setSofaScore(Integer sofaScore) { this.sofaScore = sofaScore; }
        public Integer getApacheIiScore() { return apacheIiScore; }
        public void setApacheIiScore(Integer apacheIiScore) { this.apacheIiScore = apacheIiScore; }
        public String getVentilatorMode() { return ventilatorMode; }
        public void setVentilatorMode(String ventilatorMode) { this.ventilatorMode = ventilatorMode; }
        public Integer getFio2Pct() { return fio2Pct; }
        public void setFio2Pct(Integer fio2Pct) { this.fio2Pct = fio2Pct; }
        public Double getPeepCmH2o() { return peepCmH2o; }
        public void setPeepCmH2o(Double peepCmH2o) { this.peepCmH2o = peepCmH2o; }
        public Boolean getNicuPhototherapyActive() { return nicuPhototherapyActive; }
        public void setNicuPhototherapyActive(Boolean nicuPhototherapyActive) { this.nicuPhototherapyActive = nicuPhototherapyActive; }
        public Boolean getKangarooMotherCare() { return kangarooMotherCare; }
        public void setKangarooMotherCare(Boolean kangarooMotherCare) { this.kangarooMotherCare = kangarooMotherCare; }
        public Integer getFluidBalanceMl24h() { return fluidBalanceMl24h; }
        public void setFluidBalanceMl24h(Integer fluidBalanceMl24h) { this.fluidBalanceMl24h = fluidBalanceMl24h; }
        public String getRecordedAt() { return recordedAt; }
        public void setRecordedAt(String recordedAt) { this.recordedAt = recordedAt; }
    }

    @Entity
    @Table(name = "dom_e_surgical_cases")
    public static class SurgicalTheatreCaseEntity {
        @Id
        private String id;
        private String theatreRoom;
        private String patientId;
        private String patientName;
        private String procedureName;
        private String leadSurgeon;
        private String anaesthetist;
        private String asaClass; // ASA I, II, III, IV
        private Boolean whoSignInVerified;
        private Boolean whoTimeOutVerified;
        private Boolean whoSignOutVerified;
        private Integer aldretePacuScore; // 0 to 10 (9+ ready for ward discharge)
        private String implantSerialNumber;
        private String status; // PRE_OP, INTRA_OP, PACU_RECOVERY, COMPLETED

        public SurgicalTheatreCaseEntity() {}

        public SurgicalTheatreCaseEntity(String id, String theatreRoom, String patientId, String patientName,
                                         String procedureName, String leadSurgeon, String anaesthetist,
                                         String asaClass, Boolean whoSignInVerified, Boolean whoTimeOutVerified,
                                         Boolean whoSignOutVerified, Integer aldretePacuScore,
                                         String implantSerialNumber, String status) {
            this.id = id;
            this.theatreRoom = theatreRoom;
            this.patientId = patientId;
            this.patientName = patientName;
            this.procedureName = procedureName;
            this.leadSurgeon = leadSurgeon;
            this.anaesthetist = anaesthetist;
            this.asaClass = asaClass;
            this.whoSignInVerified = whoSignInVerified;
            this.whoTimeOutVerified = whoTimeOutVerified;
            this.whoSignOutVerified = whoSignOutVerified;
            this.aldretePacuScore = aldretePacuScore;
            this.implantSerialNumber = implantSerialNumber;
            this.status = status;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getTheatreRoom() { return theatreRoom; }
        public void setTheatreRoom(String theatreRoom) { this.theatreRoom = theatreRoom; }
        public String getPatientId() { return patientId; }
        public void setPatientId(String patientId) { this.patientId = patientId; }
        public String getPatientName() { return patientName; }
        public void setPatientName(String patientName) { this.patientName = patientName; }
        public String getProcedureName() { return procedureName; }
        public void setProcedureName(String procedureName) { this.procedureName = procedureName; }
        public String getLeadSurgeon() { return leadSurgeon; }
        public void setLeadSurgeon(String leadSurgeon) { this.leadSurgeon = leadSurgeon; }
        public String getAnaesthetist() { return anaesthetist; }
        public void setAnaesthetist(String anaesthetist) { this.anaesthetist = anaesthetist; }
        public String getAsaClass() { return asaClass; }
        public void setAsaClass(String asaClass) { this.asaClass = asaClass; }
        public Boolean getWhoSignInVerified() { return whoSignInVerified; }
        public void setWhoSignInVerified(Boolean whoSignInVerified) { this.whoSignInVerified = whoSignInVerified; }
        public Boolean getWhoTimeOutVerified() { return whoTimeOutVerified; }
        public void setWhoTimeOutVerified(Boolean whoTimeOutVerified) { this.whoTimeOutVerified = whoTimeOutVerified; }
        public Boolean getWhoSignOutVerified() { return whoSignOutVerified; }
        public void setWhoSignOutVerified(Boolean whoSignOutVerified) { this.whoSignOutVerified = whoSignOutVerified; }
        public Integer getAldretePacuScore() { return aldretePacuScore; }
        public void setAldretePacuScore(Integer aldretePacuScore) { this.aldretePacuScore = aldretePacuScore; }
        public String getImplantSerialNumber() { return implantSerialNumber; }
        public void setImplantSerialNumber(String implantSerialNumber) { this.implantSerialNumber = implantSerialNumber; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }

    private final EmergencyBayRepository edRepository;
    private final IcuNicuFlowsheetRepository icuRepository;
    private final SurgicalTheatreCaseRepository theatreRepository;
    private final OutboxEventService outboxService;

    public InpatientAcuteDomainController(
            EmergencyBayRepository edRepository,
            IcuNicuFlowsheetRepository icuRepository,
            SurgicalTheatreCaseRepository theatreRepository,
            OutboxEventService outboxService) {
        this.edRepository = edRepository;
        this.icuRepository = icuRepository;
        this.theatreRepository = theatreRepository;
        this.outboxService = outboxService;
    }

    @PostConstruct
    public void seedData() {
        if (edRepository.count() == 0) {
            edRepository.saveAll(List.of(
                new EmergencyBayEntity("ed-01", "ED-RESUS-01", "p-103", "Amara Kante", 1, 8,
                    "Severe Cerebral Malaria + Convulsions", "RN Marie-Claire Ngo", false, "RESUSCITATION"),
                new EmergencyBayEntity("ed-02", "ED-BAY-04", "p-101", "Maria Elena Santos", 2, 5,
                    "Hypertensive Emergency BP 184/112 mmHg", "RN Paul Biyong", false, "OCCUPIED")
            ));
        }
        if (icuRepository.count() == 0) {
            icuRepository.saveAll(List.of(
                new IcuNicuFlowsheetEntity("icu-01", "ICU", "ICU-BED-02", "p-103", "Amara Kante",
                    6, 14, "CPAP", 45, 6.0, false, false, -180),
                new IcuNicuFlowsheetEntity("nicu-01", "NICU", "NICU-INC-01", "p-neo-01", "Bébé de Fatou Kante",
                    2, 5, "HFNC", 30, 4.0, true, true, 45)
            ));
        }
        if (theatreRepository.count() == 0) {
            theatreRepository.saveAll(List.of(
                new SurgicalTheatreCaseEntity("ot-01", "BLOC-OP-01", "p-104", "Samuel Osei",
                    "Total Knee Arthroplasty (Right)", "Prof. Henri Essomba", "Dr. Alain Ndi (Anaesthesia)",
                    "ASA II", true, true, true, 9, "IMPL-ZIMMER-CM-2026-9921", "PACU_RECOVERY")
            ));
        }
    }

    @GetMapping("/ed-bays")
    @Operation(summary = "Module 19 & 20: Live Emergency Department bay tracking board with Acuity & NEWS2 scores")
    public List<EmergencyBayEntity> getEmergencyBays() {
        return edRepository.findAll();
    }

    @PostMapping("/ed-bays")
    @Operation(summary = "Module 20: Update ED bay triage acuity, NEWS2 early warning score or trigger Code Blue")
    public ResponseEntity<EmergencyBayEntity> saveEmergencyBay(@RequestBody EmergencyBayEntity bay) {
        if (bay.getId() == null) bay.setId("ed-" + UUID.randomUUID().toString().substring(0, 6));
        bay.setUpdatedAt(Instant.now().toString());
        EmergencyBayEntity saved = edRepository.save(bay);
        outboxService.publish(DomainEvent.create(
            "EmergencyBayUpdated", "DOMAIN_E", "EmergencyBay", saved.getId(), "th-hgy-001",
            saved.getAssignedNurse(), "{\"bayCode\":\"" + saved.getBayCode() + "\",\"news2\":" + saved.getNews2Score() + "}"
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/icu-flowsheets")
    @Operation(summary = "Module 21 & 24: Hourly Critical Care (ICU/HDU) & Neonatal (NICU) telemetry flow sheets")
    public List<IcuNicuFlowsheetEntity> getIcuFlowsheets() {
        return icuRepository.findAll();
    }

    @PostMapping("/icu-flowsheets")
    @Operation(summary = "Module 21 & 24: Record hourly ICU/NICU SOFA/APACHE II & ventilator/phototherapy parameters")
    public ResponseEntity<IcuNicuFlowsheetEntity> saveIcuFlowsheet(@RequestBody IcuNicuFlowsheetEntity flowsheet) {
        if (flowsheet.getId() == null) flowsheet.setId("icu-" + UUID.randomUUID().toString().substring(0, 6));
        flowsheet.setRecordedAt(Instant.now().toString());
        return ResponseEntity.status(HttpStatus.CREATED).body(icuRepository.save(flowsheet));
    }

    @GetMapping("/surgical-cases")
    @Operation(summary = "Module 22: Operating Theatre schedule, WHO Surgical Safety Checklist & PACU Aldrete scores")
    public List<SurgicalTheatreCaseEntity> getSurgicalCases() {
        return theatreRepository.findAll();
    }

    @PostMapping("/surgical-cases")
    @Operation(summary = "Module 22: Record WHO surgical checklist sign-off, anaesthesia ASA class & implant registry")
    public ResponseEntity<SurgicalTheatreCaseEntity> saveSurgicalCase(@RequestBody SurgicalTheatreCaseEntity surgicalCase) {
        if (surgicalCase.getId() == null) surgicalCase.setId("ot-" + UUID.randomUUID().toString().substring(0, 6));
        return ResponseEntity.status(HttpStatus.CREATED).body(theatreRepository.save(surgicalCase));
    }
}

@Repository
interface EmergencyBayRepository extends JpaRepository<InpatientAcuteDomainController.EmergencyBayEntity, String> {}

@Repository
interface IcuNicuFlowsheetRepository extends JpaRepository<InpatientAcuteDomainController.IcuNicuFlowsheetEntity, String> {}

@Repository
interface SurgicalTheatreCaseRepository extends JpaRepository<InpatientAcuteDomainController.SurgicalTheatreCaseEntity, String> {}
