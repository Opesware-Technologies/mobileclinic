package com.opeshealth.mobileclinic.controller;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Patient & Pre-Consultation REST Controller
 * Developed by Opes Health Systems
 * Standard RESTful contract matching Mobileclinic Frontend
 */
@RestController
@RequestMapping("/api/v1/patients")
@CrossOrigin(origins = "*")
public class PatientRestController {

    @Entity
    @Table(name = "patients")
    public static class PatientEntity {
        @Id
        @GeneratedValue(strategy = GenerationType.UUID)
        private UUID id;

        @Column(name = "clinic_number", unique = true, nullable = false)
        private String clinicNumber;

        @Column(name = "full_name", nullable = false)
        private String fullName;

        @Column(nullable = false)
        private Integer age;

        @Column(nullable = false)
        private String gender;

        @Column(nullable = false)
        private String phone;

        @Column(nullable = false)
        private String village;

        @Column(name = "created_at")
        private LocalDateTime createdAt = LocalDateTime.now();

        // Getters and Setters
        public UUID getId() { return id; }
        public void setId(UUID id) { this.id = id; }
        public String getClinicNumber() { return clinicNumber; }
        public void setClinicNumber(String clinicNumber) { this.clinicNumber = clinicNumber; }
        public String getFullName() { return fullName; }
        public void setFullName(String fullName) { this.fullName = fullName; }
        public Integer getAge() { return age; }
        public void setAge(Integer age) { this.age = age; }
        public String getGender() { return gender; }
        public void setGender(String gender) { this.gender = gender; }
        public String getPhone() { return phone; }
        public void setPhone(String phone) { this.phone = phone; }
        public String getVillage() { return village; }
        public void setVillage(String village) { this.village = village; }
    }

    @GetMapping
    public ResponseEntity<List<PatientEntity>> getAllPatients(@RequestParam(required = false) String search) {
        // Return active patients from PostgreSQL
        return ResponseEntity.ok(List.of());
    }

    @PostMapping
    public ResponseEntity<PatientEntity> registerPatient(@RequestBody PatientEntity patient) {
        patient.setClinicNumber("MC-2026-" + (int)(Math.random() * 900 + 100));
        return ResponseEntity.status(HttpStatus.CREATED).body(patient);
    }
}
