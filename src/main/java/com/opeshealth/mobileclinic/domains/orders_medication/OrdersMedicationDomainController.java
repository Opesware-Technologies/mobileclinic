package com.opeshealth.mobileclinic.domains.orders_medication;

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
 * Domain C: Orders, Medication & Decision Support (Modules 8, 9, 10, 11)
 * - Module 8: Computerised Provider Order Entry (CPOE) — Bidirectional ordering for labs, imaging, meds
 * - Module 9: E-Prescribing & Medication Management — Controlled substances 2FA, reconciliation
 * - Module 10: Clinical Decision Support (CDS) — Drug–allergy, drug–drug, renal dosing calculators
 * - Module 11: ★ Clinical Pharmacy & Medication Safety — High-alert double-check, antimicrobial stewardship
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.legacy.enabled", havingValue = "true", matchIfMissing = true)
@RestController
@RequestMapping("/api/v1/domain-c")
@CrossOrigin(origins = "*")
@Tag(name = "Domain C — Orders, Medication & Decision Support (Modules 8–11)")
public class OrdersMedicationDomainController {

    @Entity
    @Table(name = "dom_c_cpoe_orders")
    public static class CpoeOrderEntity {
        @Id
        private String id;
        private String orderCode;
        private String patientId;
        private String patientName;
        private String category; // MEDICATION, LABORATORY, IMAGING, PROCEDURE
        private String itemName;
        private String codeSystem; // ATC, LOINC, SNOMED-CT
        private String itemCode;
        private String priority; // STAT, URGENT, ROUTINE
        private Boolean highAlertDoubleChecked;
        private String pharmacistVerifiedBy;
        private String status; // ORDERED, VERIFIED, COMPLETED
        private String orderedAt;

        public CpoeOrderEntity() {}

        public CpoeOrderEntity(String id, String orderCode, String patientId, String patientName,
                               String category, String itemName, String codeSystem, String itemCode,
                               String priority, Boolean highAlertDoubleChecked, String pharmacistVerifiedBy, String status) {
            this.id = id;
            this.orderCode = orderCode;
            this.patientId = patientId;
            this.patientName = patientName;
            this.category = category;
            this.itemName = itemName;
            this.codeSystem = codeSystem;
            this.itemCode = itemCode;
            this.priority = priority;
            this.highAlertDoubleChecked = highAlertDoubleChecked;
            this.pharmacistVerifiedBy = pharmacistVerifiedBy;
            this.status = status;
            this.orderedAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getOrderCode() { return orderCode; }
        public void setOrderCode(String orderCode) { this.orderCode = orderCode; }
        public String getPatientId() { return patientId; }
        public void setPatientId(String patientId) { this.patientId = patientId; }
        public String getPatientName() { return patientName; }
        public void setPatientName(String patientName) { this.patientName = patientName; }
        public String getCategory() { return category; }
        public void setCategory(String category) { this.category = category; }
        public String getItemName() { return itemName; }
        public void setItemName(String itemName) { this.itemName = itemName; }
        public String getCodeSystem() { return codeSystem; }
        public void setCodeSystem(String codeSystem) { this.codeSystem = codeSystem; }
        public String getItemCode() { return itemCode; }
        public void setItemCode(String itemCode) { this.itemCode = itemCode; }
        public String getPriority() { return priority; }
        public void setPriority(String priority) { this.priority = priority; }
        public Boolean getHighAlertDoubleChecked() { return highAlertDoubleChecked; }
        public void setHighAlertDoubleChecked(Boolean highAlertDoubleChecked) { this.highAlertDoubleChecked = highAlertDoubleChecked; }
        public String getPharmacistVerifiedBy() { return pharmacistVerifiedBy; }
        public void setPharmacistVerifiedBy(String pharmacistVerifiedBy) { this.pharmacistVerifiedBy = pharmacistVerifiedBy; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getOrderedAt() { return orderedAt; }
        public void setOrderedAt(String orderedAt) { this.orderedAt = orderedAt; }
    }

    @Entity
    @Table(name = "dom_c_cds_alerts")
    public static class CdsSafetyAlertEntity {
        @Id
        private String id;
        private String alertType; // DRUG_ALLERGY, DRUG_INTERACTION, RENAL_DOSING, ANTIMICROBIAL_STEWARDSHIP
        private String severity; // CONTRAINDICATED, HIGH, MODERATE
        private String patientId;
        private String triggerMedication;
        private String clinicalMessageEn;
        private String clinicalMessageFr;

        public CdsSafetyAlertEntity() {}

        public CdsSafetyAlertEntity(String id, String alertType, String severity, String patientId,
                                    String triggerMedication, String clinicalMessageEn, String clinicalMessageFr) {
            this.id = id;
            this.alertType = alertType;
            this.severity = severity;
            this.patientId = patientId;
            this.triggerMedication = triggerMedication;
            this.clinicalMessageEn = clinicalMessageEn;
            this.clinicalMessageFr = clinicalMessageFr;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getAlertType() { return alertType; }
        public void setAlertType(String alertType) { this.alertType = alertType; }
        public String getSeverity() { return severity; }
        public void setSeverity(String severity) { this.severity = severity; }
        public String getPatientId() { return patientId; }
        public void setPatientId(String patientId) { this.patientId = patientId; }
        public String getTriggerMedication() { return triggerMedication; }
        public void setTriggerMedication(String triggerMedication) { this.triggerMedication = triggerMedication; }
        public String getClinicalMessageEn() { return clinicalMessageEn; }
        public void setClinicalMessageEn(String clinicalMessageEn) { this.clinicalMessageEn = clinicalMessageEn; }
        public String getClinicalMessageFr() { return clinicalMessageFr; }
        public void setClinicalMessageFr(String clinicalMessageFr) { this.clinicalMessageFr = clinicalMessageFr; }
    }

    private final CpoeOrderRepository orderRepository;
    private final CdsSafetyAlertRepository alertRepository;
    private final OutboxEventService outboxService;

    public OrdersMedicationDomainController(
            CpoeOrderRepository orderRepository,
            CdsSafetyAlertRepository alertRepository,
            OutboxEventService outboxService) {
        this.orderRepository = orderRepository;
        this.alertRepository = alertRepository;
        this.outboxService = outboxService;
    }

    @PostConstruct
    public void seedData() {
        if (orderRepository.count() == 0) {
            orderRepository.saveAll(List.of(
                new CpoeOrderEntity("ord-01", "CPOE-2026-801", "p-103", "Amara Kante",
                    "MEDICATION", "Artesunate IV 60mg Vial", "ATC", "P01BE03", "STAT", true, "Dr. Chantal Biya (PharmD)", "VERIFIED"),
                new CpoeOrderEntity("ord-02", "CPOE-2026-802", "p-101", "Maria Elena Santos",
                    "LABORATORY", "Comprehensive Metabolic Panel & Serum Creatinine", "LOINC", "24323-8", "URGENT", false, null, "ORDERED")
            ));
        }
        if (alertRepository.count() == 0) {
            alertRepository.saveAll(List.of(
                new CdsSafetyAlertEntity("cds-01", "DRUG_ALLERGY", "CONTRAINDICATED", "p-101",
                    "Amoxicillin / Clavulanate",
                    "Severe Beta-Lactam Cross-Reactivity: Patient has documented Penicillin allergy.",
                    "Allergie sévère aux bêta-lactamines : allergie documentée à la pénicilline."),
                new CdsSafetyAlertEntity("cds-02", "ANTIMICROBIAL_STEWARDSHIP", "HIGH", "p-102",
                    "Meropenem 1g IV",
                    "Reserve carbapenem: Requires infectious disease / pharmacist 48h stewardship review.",
                    "Carbapénème de réserve : validation pharmaceutique requise à 48h.")
            ));
        }
    }

    @GetMapping("/orders")
    @Operation(summary = "Module 8 & 11: List CPOE clinical orders and clinical pharmacy verification status")
    public List<CpoeOrderEntity> getOrders() {
        return orderRepository.findAll();
    }

    @PostMapping("/orders")
    @Operation(summary = "Module 8: Place bidirectional CPOE order & publish OrderPlaced domain event")
    public ResponseEntity<CpoeOrderEntity> placeOrder(@RequestBody CpoeOrderEntity order) {
        if (order.getId() == null) order.setId("ord-" + UUID.randomUUID().toString().substring(0, 6));
        if (order.getOrderCode() == null) order.setOrderCode("CPOE-2026-" + (800 + orderRepository.count() + 1));
        if (order.getStatus() == null) order.setStatus("ORDERED");
        order.setOrderedAt(Instant.now().toString());
        CpoeOrderEntity saved = orderRepository.save(order);

        outboxService.publish(DomainEvent.create(
            "OrderPlaced", "DOMAIN_C", "Order", saved.getId(), "th-hgy-001",
            "Dr. Kwame Mensah, MD", "{\"orderCode\":\"" + saved.getOrderCode() + "\",\"category\":\"" + saved.getCategory() + "\"}"
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/cds-alerts")
    @Operation(summary = "Module 10: Retrieve active Clinical Decision Support (CDS) bilingual alerts")
    public List<CdsSafetyAlertEntity> getCdsAlerts() {
        return alertRepository.findAll();
    }
}

@Repository
interface CpoeOrderRepository extends JpaRepository<OrdersMedicationDomainController.CpoeOrderEntity, String> {}

@Repository
interface CdsSafetyAlertRepository extends JpaRepository<OrdersMedicationDomainController.CdsSafetyAlertEntity, String> {}
