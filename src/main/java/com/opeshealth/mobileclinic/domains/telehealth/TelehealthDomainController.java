package com.opeshealth.mobileclinic.domains.telehealth;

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
 * Domain H: Telehealth, Digital & Patient Engagement (Modules 45–49)
 * - 45: Telehealth & Virtual Care (Low-bandwidth video, store-and-forward specialist consults)
 * - 46: Patient Portal & Mobile App (Bilingual PHR, lab access, online booking)
 * - 47: Remote Patient Monitoring (RPM) & IoT Wearables
 * - 48: Patient CRM, Campaigns & Feedback (NPS surveys)
 * - 49: ★ Medical Tourism & International Patient Services (Visa letters, airport pickup, multi-currency)
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.legacy.enabled", havingValue = "true", matchIfMissing = true)
@RestController
@RequestMapping("/api/v1/domain-h")
@CrossOrigin(origins = "*")
@Tag(name = "Domain H — Telehealth, RPM, Patient Portal & Medical Tourism (Modules 45–49)")
public class TelehealthDomainController {

    @Entity
    @Table(name = "dom_h_teleconsults")
    public static class TelehealthConsultEntity {
        @Id
        private String id;
        private String patientId;
        private String patientName;
        private String spokeClinic;
        private String hubSpecialist;
        private String specialty;
        private String bandwidthMode; // LOW_BANDWIDTH_AUDIO_STORE_FORWARD, HD_WEBRTC
        private String status; // SCHEDULED, ACTIVE, COMPLETED
        private String scheduledAt;

        public TelehealthConsultEntity() {}

        public TelehealthConsultEntity(String id, String patientId, String patientName, String spokeClinic,
                                       String hubSpecialist, String specialty, String bandwidthMode, String status) {
            this.id = id;
            this.patientId = patientId;
            this.patientName = patientName;
            this.spokeClinic = spokeClinic;
            this.hubSpecialist = hubSpecialist;
            this.specialty = specialty;
            this.bandwidthMode = bandwidthMode;
            this.status = status;
            this.scheduledAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getPatientId() { return patientId; }
        public void setPatientId(String patientId) { this.patientId = patientId; }
        public String getPatientName() { return patientName; }
        public void setPatientName(String patientName) { this.patientName = patientName; }
        public String getSpokeClinic() { return spokeClinic; }
        public void setSpokeClinic(String spokeClinic) { this.spokeClinic = spokeClinic; }
        public String getHubSpecialist() { return hubSpecialist; }
        public void setHubSpecialist(String hubSpecialist) { this.hubSpecialist = hubSpecialist; }
        public String getSpecialty() { return specialty; }
        public void setSpecialty(String specialty) { this.specialty = specialty; }
        public String getBandwidthMode() { return bandwidthMode; }
        public void setBandwidthMode(String bandwidthMode) { this.bandwidthMode = bandwidthMode; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getScheduledAt() { return scheduledAt; }
        public void setScheduledAt(String scheduledAt) { this.scheduledAt = scheduledAt; }
    }

    private final TelehealthConsultRepository repository;

    public TelehealthDomainController(TelehealthConsultRepository repository) {
        this.repository = repository;
    }

    @PostConstruct
    public void seedData() {
        if (repository.count() == 0) {
            repository.saveAll(List.of(
                new TelehealthConsultEntity("tele-01", "p-103", "Amara Kante",
                    "CSI de Maroua Urbain (Far North)", "Prof. Diane Ngono (Yaoundé Central)",
                    "Paediatric Critical Care", "LOW_BANDWIDTH_AUDIO_STORE_FORWARD", "COMPLETED"),
                new TelehealthConsultEntity("tele-02", "p-101", "Maria Elena Santos",
                    "Hôpital de District de Bonassama", "Dr. Alain Ndi (Douala General)",
                    "Cardiology", "HD_WEBRTC", "SCHEDULED")
            ));
        }
    }

    @GetMapping("/consults")
    @Operation(summary = "Module 45–49: List Telehealth & Store-and-Forward Specialist Consultations")
    public List<TelehealthConsultEntity> getConsults() {
        return repository.findAll();
    }

    @PostMapping("/consults")
    @Operation(summary = "Module 45: Request new hub-and-spoke teleconsultation")
    public ResponseEntity<TelehealthConsultEntity> createConsult(@RequestBody TelehealthConsultEntity consult) {
        if (consult.getId() == null) consult.setId("tele-" + UUID.randomUUID().toString().substring(0, 6));
        consult.setScheduledAt(Instant.now().toString());
        return ResponseEntity.status(HttpStatus.CREATED).body(repository.save(consult));
    }
}

@Repository
interface TelehealthConsultRepository extends JpaRepository<TelehealthDomainController.TelehealthConsultEntity, String> {}
