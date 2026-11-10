package com.opeshealth.mobileclinic.controller;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Mobile Van Inventory REST Controller
 * Developed by Opes Health Systems
 * Spring Boot 3.x / PostgreSQL JPA Service
 */
@RestController
@RequestMapping("/api/v1/inventory")
@CrossOrigin(origins = "*")
public class InventoryRestController {

    @Entity
    @Table(name = "inventory_items")
    public static class InventoryItemEntity {
        @Id
        @GeneratedValue(strategy = GenerationType.UUID)
        private UUID id;

        @Column(name = "name", nullable = false)
        private String name;

        @Column(name = "generic_name", nullable = false)
        private String genericName;

        @Column(nullable = false)
        private String category;

        @Column(nullable = false)
        private String form;

        @Column(nullable = false)
        private String unit;

        @Column(name = "stock_quantity", nullable = false)
        private Integer stockQuantity = 0;

        @Column(name = "min_threshold", nullable = false)
        private Integer minThreshold = 10;

        @Column(name = "batch_number", nullable = false)
        private String batchNumber;

        @Column(name = "expiry_date", nullable = false)
        private LocalDate expiryDate;

        // Getters and Setters
        public UUID getId() { return id; }
        public void setId(UUID id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getGenericName() { return genericName; }
        public void setGenericName(String genericName) { this.genericName = genericName; }
        public String getCategory() { return category; }
        public void setCategory(String category) { this.category = category; }
        public String getForm() { return form; }
        public void setForm(String form) { this.form = form; }
        public String getUnit() { return unit; }
        public void setUnit(String unit) { this.unit = unit; }
        public Integer getStockQuantity() { return stockQuantity; }
        public void setStockQuantity(Integer stockQuantity) { this.stockQuantity = stockQuantity; }
        public Integer getMinThreshold() { return minThreshold; }
        public void setMinThreshold(Integer minThreshold) { this.minThreshold = minThreshold; }
        public String getBatchNumber() { return batchNumber; }
        public void setBatchNumber(String batchNumber) { this.batchNumber = batchNumber; }
        public LocalDate getExpiryDate() { return expiryDate; }
        public void setExpiryDate(LocalDate expiryDate) { this.expiryDate = expiryDate; }
    }

    @GetMapping
    public ResponseEntity<List<InventoryItemEntity>> getVanStock() {
        return ResponseEntity.ok(List.of());
    }

    @PostMapping("/restock")
    public ResponseEntity<InventoryItemEntity> addBatch(@RequestBody InventoryItemEntity item) {
        return ResponseEntity.status(HttpStatus.CREATED).body(item);
    }
}
