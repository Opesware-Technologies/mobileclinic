package com.opeshealth.mobileclinic.domains.operations_supply;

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
 * Domain J: Operations, Supply Chain & Facility (Modules 58–69)
 * - 58: Inventory, Procurement & Supply Chain (CENAME essential medicines, FEFO expiry, stock reorder)
 * - 59: Biomedical Asset & Equipment Maintenance
 * - 60: Central Sterile Supply (CSSD) — Autoclave cycles & biological indicators
 * - 61: Housekeeping & Environmental Services
 * - 62: Dietary & Food Services
 * - 63: Linen & Laundry
 * - 64: ★ Medical Waste Management — Incineration manifests
 * - 65: Mortuary — Cold-storage & body release verification
 * - 66: ★ Porter & Internal Patient Transport
 * - 67: Ambulance & Fleet (GPS & paramedic ePCR)
 * - 68: Visitor, Security & Parking (Mortuary exit pass verification)
 * - 69: ★ Facility, Utilities & Emergency Preparedness (Oxygen manifold bar, generator diesel logs)
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.legacy.enabled", havingValue = "true", matchIfMissing = true)
@RestController
@RequestMapping("/api/v1/domain-j")
@CrossOrigin(origins = "*")
@Tag(name = "Domain J — Supply Chain, CSSD, Biomedical Assets, Mortuary & Utilities (Modules 58–69)")
public class OperationsSupplyDomainController {

    @Entity
    @Table(name = "dom_j_inventory_stock")
    public static class SupplyInventoryEntity {
        @Id
        private String id;
        private String itemCode;
        private String genericName;
        private String category;
        private Integer quantityOnHand;
        private Integer reorderThreshold;
        private String batchNumber;
        private String expiryDate;
        private Long unitCostXaf;

        public SupplyInventoryEntity() {}

        public SupplyInventoryEntity(String id, String itemCode, String genericName, String category,
                                     Integer quantityOnHand, Integer reorderThreshold, String batchNumber,
                                     String expiryDate, Long unitCostXaf) {
            this.id = id;
            this.itemCode = itemCode;
            this.genericName = genericName;
            this.category = category;
            this.quantityOnHand = quantityOnHand;
            this.reorderThreshold = reorderThreshold;
            this.batchNumber = batchNumber;
            this.expiryDate = expiryDate;
            this.unitCostXaf = unitCostXaf;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getItemCode() { return itemCode; }
        public void setItemCode(String itemCode) { this.itemCode = itemCode; }
        public String getGenericName() { return genericName; }
        public void setGenericName(String genericName) { this.genericName = genericName; }
        public String getCategory() { return category; }
        public void setCategory(String category) { this.category = category; }
        public Integer getQuantityOnHand() { return quantityOnHand; }
        public void setQuantityOnHand(Integer quantityOnHand) { this.quantityOnHand = quantityOnHand; }
        public Integer getReorderThreshold() { return reorderThreshold; }
        public void setReorderThreshold(Integer reorderThreshold) { this.reorderThreshold = reorderThreshold; }
        public String getBatchNumber() { return batchNumber; }
        public void setBatchNumber(String batchNumber) { this.batchNumber = batchNumber; }
        public String getExpiryDate() { return expiryDate; }
        public void setExpiryDate(String expiryDate) { this.expiryDate = expiryDate; }
        public Long getUnitCostXaf() { return unitCostXaf; }
        public void setUnitCostXaf(Long unitCostXaf) { this.unitCostXaf = unitCostXaf; }
    }

    @Entity
    @Table(name = "dom_j_facility_utilities")
    public static class FacilityUtilityLogEntity {
        @Id
        private String id;
        private String systemType; // MEDICAL_OXYGEN_MANIFOLD, GENERATOR_BACKUP, CSSD_AUTOCLAVE, MORTUARY_CHAMBER
        private String metricLabel;
        private String currentReading;
        private String status; // NOMINAL, WARNING, CRITICAL
        private String loggedAt;

        public FacilityUtilityLogEntity() {}

        public FacilityUtilityLogEntity(String id, String systemType, String metricLabel, String currentReading, String status) {
            this.id = id;
            this.systemType = systemType;
            this.metricLabel = metricLabel;
            this.currentReading = currentReading;
            this.status = status;
            this.loggedAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getSystemType() { return systemType; }
        public void setSystemType(String systemType) { this.systemType = systemType; }
        public String getMetricLabel() { return metricLabel; }
        public void setMetricLabel(String metricLabel) { this.metricLabel = metricLabel; }
        public String getCurrentReading() { return currentReading; }
        public void setCurrentReading(String currentReading) { this.currentReading = currentReading; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getLoggedAt() { return loggedAt; }
        public void setLoggedAt(String loggedAt) { this.loggedAt = loggedAt; }
    }

    private final SupplyInventoryRepository inventoryRepository;
    private final FacilityUtilityLogRepository utilityRepository;

    public OperationsSupplyDomainController(
            SupplyInventoryRepository inventoryRepository,
            FacilityUtilityLogRepository utilityRepository) {
        this.inventoryRepository = inventoryRepository;
        this.utilityRepository = utilityRepository;
    }

    @PostConstruct
    public void seedData() {
        if (inventoryRepository.count() == 0) {
            inventoryRepository.saveAll(List.of(
                new SupplyInventoryEntity("inv-01", "CENAME-ART-001", "Artemether 20mg + Lumefantrine 120mg (Coartem)",
                    "Antimalarial", 480, 100, "BATCH-CM-2026-A9", "2028-06-30", 1500L),
                new SupplyInventoryEntity("inv-02", "CENAME-INS-004", "Insulin Glargine 100 IU/mL Pen",
                    "Endocrine", 65, 25, "BATCH-CM-2026-I2", "2027-11-15", 8500L)
            ));
        }
        if (utilityRepository.count() == 0) {
            utilityRepository.saveAll(List.of(
                new FacilityUtilityLogEntity("util-01", "MEDICAL_OXYGEN_MANIFOLD", "Central Oxygen Bank Pressure", "4.8 Bar (98% Purity)", "NOMINAL"),
                new FacilityUtilityLogEntity("util-02", "GENERATOR_BACKUP", "Caterpillar 500kVA Diesel Reserve", "84% Tank (1,680 Litres)", "NOMINAL"),
                new FacilityUtilityLogEntity("util-03", "CSSD_AUTOCLAVE", "Sterilizer #2 Geobacillus Biological Indicator", "134°C · Negative Spore Growth", "NOMINAL")
            ));
        }
    }

    @GetMapping("/inventory")
    @Operation(summary = "Module 58: List CENAME Central & Sub-Store Inventory")
    public List<SupplyInventoryEntity> getInventory() {
        return inventoryRepository.findAll();
    }

    @PostMapping("/inventory")
    @Operation(summary = "Module 58: Receive new stock batch into CENAME facility store")
    public ResponseEntity<SupplyInventoryEntity> receiveStock(@RequestBody SupplyInventoryEntity item) {
        if (item.getId() == null) item.setId("inv-" + UUID.randomUUID().toString().substring(0, 6));
        return ResponseEntity.status(HttpStatus.CREATED).body(inventoryRepository.save(item));
    }

    @GetMapping("/utilities")
    @Operation(summary = "Module 60, 65 & 69: List CSSD Sterilization, Oxygen Manifold & Backup Generator Logs")
    public List<FacilityUtilityLogEntity> getUtilityLogs() {
        return utilityRepository.findAll();
    }
}

@Repository
interface SupplyInventoryRepository extends JpaRepository<OperationsSupplyDomainController.SupplyInventoryEntity, String> {}

@Repository
interface FacilityUtilityLogRepository extends JpaRepository<OperationsSupplyDomainController.FacilityUtilityLogEntity, String> {}
