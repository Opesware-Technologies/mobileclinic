package com.opeshealth.mobileclinic.domains.patient_access;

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
import java.util.*;

/**
 * Domain A: Patient Access & Front Office (Modules 1, 2, 3, 4)
 * - Module 1: Master Patient Index (MPI) & Registration (Opescare Health ID, INS, CNI, Biometrics, Wristband)
 * - Module 2: Scheduling & Appointments (Multi-facility calendar, SMS/WhatsApp/Voice IVR reminders)
 * - Module 3: Queue & Patient Flow (Token tickets, waiting-room display, self-service kiosk, location tracking)
 * - Module 4: Consent & e-Signature Management (Consent versioning, digital signature, withdrawal tracking)
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.legacy.enabled", havingValue = "true", matchIfMissing = true)
@RestController
@RequestMapping("/api/v1/domain-a")
@CrossOrigin(origins = "*")
@Tag(name = "Domain A — Patient Access & Front Office (Modules 1–4)")
public class PatientAccessDomainController {

    @Entity
    @Table(name = "dom_a_mpi_patients")
    public static class MpiPatientEntity {
        @Id
        private String id;
        private String clinicNumber;
        private String nationalHealthId;
        private String cniNumber;
        private String fullName;
        private Integer age;
        private String gender;
        private String phone;
        private String preferredLanguage; // 'fr' or 'en'
        private String village;
        private String region;
        private String healthDistrict;
        private String emergencyContact;
        private String knownAllergies;
        private String chronicConditions;
        private String registeredAt;

        public MpiPatientEntity() {}

        public MpiPatientEntity(String id, String clinicNumber, String nationalHealthId, String cniNumber,
                                String fullName, Integer age, String gender, String phone, String preferredLanguage,
                                String village, String region, String healthDistrict, String emergencyContact,
                                String knownAllergies, String chronicConditions) {
            this.id = id;
            this.clinicNumber = clinicNumber;
            this.nationalHealthId = nationalHealthId;
            this.cniNumber = cniNumber;
            this.fullName = fullName;
            this.age = age;
            this.gender = gender;
            this.phone = phone;
            this.preferredLanguage = preferredLanguage;
            this.village = village;
            this.region = region;
            this.healthDistrict = healthDistrict;
            this.emergencyContact = emergencyContact;
            this.knownAllergies = knownAllergies;
            this.chronicConditions = chronicConditions;
            this.registeredAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getClinicNumber() { return clinicNumber; }
        public void setClinicNumber(String clinicNumber) { this.clinicNumber = clinicNumber; }
        public String getNationalHealthId() { return nationalHealthId; }
        public void setNationalHealthId(String nationalHealthId) { this.nationalHealthId = nationalHealthId; }
        public String getCniNumber() { return cniNumber; }
        public void setCniNumber(String cniNumber) { this.cniNumber = cniNumber; }
        public String getFullName() { return fullName; }
        public void setFullName(String fullName) { this.fullName = fullName; }
        public Integer getAge() { return age; }
        public void setAge(Integer age) { this.age = age; }
        public String getGender() { return gender; }
        public void setGender(String gender) { this.gender = gender; }
        public String getPhone() { return phone; }
        public void setPhone(String phone) { this.phone = phone; }
        public String getPreferredLanguage() { return preferredLanguage; }
        public void setPreferredLanguage(String preferredLanguage) { this.preferredLanguage = preferredLanguage; }
        public String getVillage() { return village; }
        public void setVillage(String village) { this.village = village; }
        public String getRegion() { return region; }
        public void setRegion(String region) { this.region = region; }
        public String getHealthDistrict() { return healthDistrict; }
        public void setHealthDistrict(String healthDistrict) { this.healthDistrict = healthDistrict; }
        public String getEmergencyContact() { return emergencyContact; }
        public void setEmergencyContact(String emergencyContact) { this.emergencyContact = emergencyContact; }
        public String getKnownAllergies() { return knownAllergies; }
        public void setKnownAllergies(String knownAllergies) { this.knownAllergies = knownAllergies; }
        public String getChronicConditions() { return chronicConditions; }
        public void setChronicConditions(String chronicConditions) { this.chronicConditions = chronicConditions; }
        public String getRegisteredAt() { return registeredAt; }
        public void setRegisteredAt(String registeredAt) { this.registeredAt = registeredAt; }
    }

    @Entity
    @Table(name = "dom_a_queue_tokens")
    public static class QueueTokenEntity {
        @Id
        private String id;
        private String tokenCode;
        private String patientId;
        private String patientName;
        private String servicePoint;
        private String priorityLevel;
        private String status; // WAITING, IN_PROGRESS, COMPLETED
        private String checkedInAt;

        public QueueTokenEntity() {}

        public QueueTokenEntity(String id, String tokenCode, String patientId, String patientName,
                                String servicePoint, String priorityLevel, String status) {
            this.id = id;
            this.tokenCode = tokenCode;
            this.patientId = patientId;
            this.patientName = patientName;
            this.servicePoint = servicePoint;
            this.priorityLevel = priorityLevel;
            this.status = status;
            this.checkedInAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getTokenCode() { return tokenCode; }
        public void setTokenCode(String tokenCode) { this.tokenCode = tokenCode; }
        public String getPatientId() { return patientId; }
        public void setPatientId(String patientId) { this.patientId = patientId; }
        public String getPatientName() { return patientName; }
        public void setPatientName(String patientName) { this.patientName = patientName; }
        public String getServicePoint() { return servicePoint; }
        public void setServicePoint(String servicePoint) { this.servicePoint = servicePoint; }
        public String getPriorityLevel() { return priorityLevel; }
        public void setPriorityLevel(String priorityLevel) { this.priorityLevel = priorityLevel; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getCheckedInAt() { return checkedInAt; }
        public void setCheckedInAt(String checkedInAt) { this.checkedInAt = checkedInAt; }
    }

    @Entity
    @Table(name = "dom_a_consents")
    public static class ConsentRecordEntity {
        @Id
        private String id;
        private String patientId;
        private String patientName;
        private String consentType; // SURGICAL, RESEARCH, TELEHEALTH, PHOTOGRAPHY
        private String templateVersion;
        private String language;
        private String status; // SIGNED, WITHDRAWN
        private String signedAt;

        public ConsentRecordEntity() {}

        public ConsentRecordEntity(String id, String patientId, String patientName, String consentType,
                                   String templateVersion, String language, String status) {
            this.id = id;
            this.patientId = patientId;
            this.patientName = patientName;
            this.consentType = consentType;
            this.templateVersion = templateVersion;
            this.language = language;
            this.status = status;
            this.signedAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getPatientId() { return patientId; }
        public void setPatientId(String patientId) { this.patientId = patientId; }
        public String getPatientName() { return patientName; }
        public void setPatientName(String patientName) { this.patientName = patientName; }
        public String getConsentType() { return consentType; }
        public void setConsentType(String consentType) { this.consentType = consentType; }
        public String getTemplateVersion() { return templateVersion; }
        public void setTemplateVersion(String templateVersion) { this.templateVersion = templateVersion; }
        public String getLanguage() { return language; }
        public void setLanguage(String language) { this.language = language; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getSignedAt() { return signedAt; }
        public void setSignedAt(String signedAt) { this.signedAt = signedAt; }
    }

    private final MpiPatientRepository patientRepository;
    private final QueueTokenRepository queueRepository;
    private final ConsentRecordRepository consentRepository;
    private final OutboxEventService outboxService;

    public PatientAccessDomainController(
            MpiPatientRepository patientRepository,
            QueueTokenRepository queueRepository,
            ConsentRecordRepository consentRepository,
            OutboxEventService outboxService) {
        this.patientRepository = patientRepository;
        this.queueRepository = queueRepository;
        this.consentRepository = consentRepository;
        this.outboxService = outboxService;
    }

    @PostConstruct
    public void seedInitialData() {
        if (patientRepository.count() == 0) {
            patientRepository.saveAll(List.of(
                new MpiPatientEntity("p-101", "CMR-LT-2026-081", "INS-CMR-2026-89102-LT", "CNI-119082341",
                    "Maria Elena Santos", 34, "female", "+237 670 23 89 01", "fr",
                    "Bonassama Village (Quartier 4)", "Littoral", "District de Santé de Bonassama",
                    "Carlos Santos (+237 670 23 89 02)", "Penicillin", "Hypertension"),
                new MpiPatientEntity("p-102", "CMR-CE-2026-082", "INS-CMR-2026-90412-CE", "CNI-104489120",
                    "Jean-Luc Dubois", 48, "male", "+237 699 45 78 90", "fr",
                    "Djoungolo Centre", "Centre", "District de Santé de Djoungolo",
                    "Claire Dubois (+237 699 45 78 91)", "None known", "Type 2 Diabetes"),
                new MpiPatientEntity("p-103", "CMR-FN-2026-083", "INS-CMR-2026-11843-FN", "CNI-MIN-88310",
                    "Amara Kante", 6, "female", "+237 655 78 01 23", "fr",
                    "Hardé / Maroua Périphérie", "Far North", "District de Santé de Maroua Urbain",
                    "Fatou Kante (Mother)", "Sulfa drugs", "None"),
                new MpiPatientEntity("p-104", "CMR-SW-2026-084", "INS-CMR-2026-44321-SW", "CNI-209114502",
                    "Samuel Osei", 58, "male", "+237 677 33 44 44", "en",
                    "Molyko Buea", "South West", "District de Santé de Buea",
                    "Grace Osei (Wife)", "None known", "Osteoarthritis")
            ));
        }
        if (queueRepository.count() == 0) {
            queueRepository.saveAll(List.of(
                new QueueTokenEntity("q-01", "TKN-OPD-014", "p-101", "Maria Elena Santos", "Consultation Générale Desk 2", "URGENT", "IN_PROGRESS"),
                new QueueTokenEntity("q-02", "TKN-LAB-009", "p-102", "Jean-Luc Dubois", "Phlebotomy & LIS Bay 1", "ROUTINE", "WAITING")
            ));
        }
        if (consentRepository.count() == 0) {
            consentRepository.saveAll(List.of(
                new ConsentRecordEntity("cns-01", "p-101", "Maria Elena Santos", "GENERAL_TREATMENT", "v2.0", "fr", "SIGNED"),
                new ConsentRecordEntity("cns-02", "p-104", "Samuel Osei", "SURGICAL_ANAESTHESIA", "v1.4", "en", "SIGNED")
            ));
        }
    }

    @GetMapping("/patients")
    @Operation(summary = "Module 1: List or search Master Patient Index (MPI) records")
    public List<MpiPatientEntity> getPatients(@RequestParam(required = false) String search) {
        List<MpiPatientEntity> all = patientRepository.findAll();
        if (search == null || search.isBlank()) return all;
        String q = search.toLowerCase();
        return all.stream()
            .filter(p -> p.getFullName().toLowerCase().contains(q)
                || p.getClinicNumber().toLowerCase().contains(q)
                || (p.getNationalHealthId() != null && p.getNationalHealthId().toLowerCase().contains(q)))
            .toList();
    }

    @PostMapping("/patients")
    @Operation(summary = "Module 1: Register new patient in MPI with Opescare Health ID & publish PatientRegistered event")
    public ResponseEntity<MpiPatientEntity> registerPatient(@RequestBody MpiPatientEntity payload) {
        if (payload.getId() == null || payload.getId().isBlank()) {
            payload.setId("p-" + UUID.randomUUID().toString().substring(0, 6));
        }
        if (payload.getClinicNumber() == null || payload.getClinicNumber().isBlank()) {
            payload.setClinicNumber("CMR-CE-2026-" + (100 + patientRepository.count() + 1));
        }
        if (payload.getNationalHealthId() == null || payload.getNationalHealthId().isBlank()) {
            payload.setNationalHealthId("INS-CMR-2026-" + (10000 + (int)(Math.random() * 89999)) + "-CE");
        }
        if (payload.getPreferredLanguage() == null) {
            payload.setPreferredLanguage("fr");
        }
        payload.setRegisteredAt(Instant.now().toString());
        MpiPatientEntity saved = patientRepository.save(payload);

        outboxService.publish(DomainEvent.create(
            "PatientRegistered",
            "DOMAIN_A",
            "Patient",
            saved.getId(),
            "th-hgy-001",
            "Front Office Registration",
            "{\"clinicNumber\":\"" + saved.getClinicNumber() + "\",\"fullName\":\"" + saved.getFullName() + "\"}"
        ));
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/queue")
    @Operation(summary = "Module 3: Live patient flow & token queue board")
    public List<QueueTokenEntity> getQueueTokens() {
        return queueRepository.findAll();
    }

    @PostMapping("/queue")
    @Operation(summary = "Module 3: Issue new queue token ticket for service point")
    public ResponseEntity<QueueTokenEntity> issueQueueToken(@RequestBody QueueTokenEntity token) {
        if (token.getId() == null) token.setId("q-" + UUID.randomUUID().toString().substring(0, 6));
        if (token.getTokenCode() == null) token.setTokenCode("TKN-OPD-" + (100 + queueRepository.count() + 1));
        if (token.getStatus() == null) token.setStatus("WAITING");
        token.setCheckedInAt(Instant.now().toString());
        return ResponseEntity.status(HttpStatus.CREATED).body(queueRepository.save(token));
    }

    @GetMapping("/consents")
    @Operation(summary = "Module 4: List versioned digital e-Consent records")
    public List<ConsentRecordEntity> getConsents() {
        return consentRepository.findAll();
    }

    @PostMapping("/consents")
    @Operation(summary = "Module 4: Record digital e-Signature consent or withdrawal")
    public ResponseEntity<ConsentRecordEntity> saveConsent(@RequestBody ConsentRecordEntity consent) {
        if (consent.getId() == null) consent.setId("cns-" + UUID.randomUUID().toString().substring(0, 6));
        consent.setSignedAt(Instant.now().toString());
        return ResponseEntity.status(HttpStatus.CREATED).body(consentRepository.save(consent));
    }
}

@Repository
interface MpiPatientRepository extends JpaRepository<PatientAccessDomainController.MpiPatientEntity, String> {}

@Repository
interface QueueTokenRepository extends JpaRepository<PatientAccessDomainController.QueueTokenEntity, String> {}

@Repository
interface ConsentRecordRepository extends JpaRepository<PatientAccessDomainController.ConsentRecordEntity, String> {}
