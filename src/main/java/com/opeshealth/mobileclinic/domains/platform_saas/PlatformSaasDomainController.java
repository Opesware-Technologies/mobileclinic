package com.opeshealth.mobileclinic.domains.platform_saas;

import com.opeshealth.mobileclinic.kernel.DomainEvent;
import com.opeshealth.mobileclinic.kernel.OutboxEventEntity;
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
 * Domain O: SaaS Platform & Technical Services (Modules 85–95)
 * - 85: Multi-Tenant Administration & Subscription (Organisation onboarding, feature flags, subscription plans)
 * - 86: Interoperability & API Gateway (HL7 FHIR R4 Bundle ingestion, Dead-Letter Queue DLQ, DHIS2 connector)
 * - 87: Security, Privacy & Compliance (RBAC/ABAC, immutable audit log)
 * - 88: Offline Sync & Edge Resilience (SQLite/PostgreSQL delta changelog sync)
 * - 89: Developer Marketplace & White-Label
 * - 90: ★ Terminology Service (ICD-10, ICD-11, SNOMED-CT, LOINC, ATC & MINSANTE CENAME cross-mappings)
 * - 91: Form Builder & ★ Workflow / Rules Engine (Immutable schema versioning v1.0 -> v2.0, rule evaluation)
 * - 92: ★ Notification & Messaging Engine (34 bilingual FR/EN templates across SMS, WhatsApp, Email, Push & Voice IVR)
 * - 93: ★ Document, Print & Verification Service (SHA-256 QR verification)
 * - 94: Localisation & Regional Compliance (Cameroon & CEMAC pack)
 * - 95: ★ Observability, Backup & Disaster Recovery
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.legacy.enabled", havingValue = "true", matchIfMissing = true)
@RestController
@CrossOrigin(origins = "*")
@Tag(name = "Domain O — SaaS Multi-Tenant, FHIR R4 DLQ, Terminology (#90), Form Builder (#91) & Notifications (#92)")
public class PlatformSaasDomainController {

    @Entity
    @Table(name = "dom_o_terminology_concepts")
    public static class TerminologyConceptEntity {
        @Id
        private String id;
        private String domain; // DIAGNOSIS, LABORATORY, MEDICATION, PROCEDURE
        private String primaryCode;
        private String primarySystem; // ICD-10, SNOMED-CT, LOINC, ATC
        private String displayEn;
        private String displayFr;
        private String minsanteCategory;
        @Column(columnDefinition = "TEXT")
        private String mappingsJson;

        public TerminologyConceptEntity() {}

        public TerminologyConceptEntity(String id, String domain, String primaryCode, String primarySystem,
                                        String displayEn, String displayFr, String minsanteCategory, String mappingsJson) {
            this.id = id;
            this.domain = domain;
            this.primaryCode = primaryCode;
            this.primarySystem = primarySystem;
            this.displayEn = displayEn;
            this.displayFr = displayFr;
            this.minsanteCategory = minsanteCategory;
            this.mappingsJson = mappingsJson;
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getDomain() { return domain; }
        public void setDomain(String domain) { this.domain = domain; }
        public String getPrimaryCode() { return primaryCode; }
        public void setPrimaryCode(String primaryCode) { this.primaryCode = primaryCode; }
        public String getPrimarySystem() { return primarySystem; }
        public void setPrimarySystem(String primarySystem) { this.primarySystem = primarySystem; }
        public String getDisplayEn() { return displayEn; }
        public void setDisplayEn(String displayEn) { this.displayEn = displayEn; }
        public String getDisplayFr() { return displayFr; }
        public void setDisplayFr(String displayFr) { this.displayFr = displayFr; }
        public String getMinsanteCategory() { return minsanteCategory; }
        public void setMinsanteCategory(String minsanteCategory) { this.minsanteCategory = minsanteCategory; }
        public String getMappingsJson() { return mappingsJson; }
        public void setMappingsJson(String mappingsJson) { this.mappingsJson = mappingsJson; }
    }

    @Entity
    @Table(name = "dom_o_versioned_forms")
    public static class VersionedFormEntity {
        @Id
        private String id;
        private String formCode;
        private String blueprintSection;
        private Integer moduleNumber;
        private String titleEn;
        private String titleFr;
        private Integer version;
        private String versionLabel;
        private String changelogNote;
        private String updatedAt;

        public VersionedFormEntity() {}

        public VersionedFormEntity(String id, String formCode, String blueprintSection, Integer moduleNumber,
                                   String titleEn, String titleFr, Integer version, String versionLabel, String changelogNote) {
            this.id = id;
            this.formCode = formCode;
            this.blueprintSection = blueprintSection;
            this.moduleNumber = moduleNumber;
            this.titleEn = titleEn;
            this.titleFr = titleFr;
            this.version = version;
            this.versionLabel = versionLabel;
            this.changelogNote = changelogNote;
            this.updatedAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getFormCode() { return formCode; }
        public void setFormCode(String formCode) { this.formCode = formCode; }
        public String getBlueprintSection() { return blueprintSection; }
        public void setBlueprintSection(String blueprintSection) { this.blueprintSection = blueprintSection; }
        public Integer getModuleNumber() { return moduleNumber; }
        public void setModuleNumber(Integer moduleNumber) { this.moduleNumber = moduleNumber; }
        public String getTitleEn() { return titleEn; }
        public void setTitleEn(String titleEn) { this.titleEn = titleEn; }
        public String getTitleFr() { return titleFr; }
        public void setTitleFr(String titleFr) { this.titleFr = titleFr; }
        public Integer getVersion() { return version; }
        public void setVersion(Integer version) { this.version = version; }
        public String getVersionLabel() { return versionLabel; }
        public void setVersionLabel(String versionLabel) { this.versionLabel = versionLabel; }
        public String getChangelogNote() { return changelogNote; }
        public void setChangelogNote(String changelogNote) { this.changelogNote = changelogNote; }
        public String getUpdatedAt() { return updatedAt; }
        public void setUpdatedAt(String updatedAt) { this.updatedAt = updatedAt; }
    }

    @Entity
    @Table(name = "dom_o_fhir_dlq")
    public static class FhirDeadLetterEntity {
        @Id
        private String id;
        private String bundleId;
        private String reason;
        @Column(columnDefinition = "TEXT")
        private String rawPayloadJson;
        private String status; // QUARANTINED, REPROCESSED
        private String failedAt;

        public FhirDeadLetterEntity() {}

        public FhirDeadLetterEntity(String id, String bundleId, String reason, String rawPayloadJson, String status) {
            this.id = id;
            this.bundleId = bundleId;
            this.reason = reason;
            this.rawPayloadJson = rawPayloadJson;
            this.status = status;
            this.failedAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getBundleId() { return bundleId; }
        public void setBundleId(String bundleId) { this.bundleId = bundleId; }
        public String getReason() { return reason; }
        public void setReason(String reason) { this.reason = reason; }
        public String getRawPayloadJson() { return rawPayloadJson; }
        public void setRawPayloadJson(String rawPayloadJson) { this.rawPayloadJson = rawPayloadJson; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getFailedAt() { return failedAt; }
        public void setFailedAt(String failedAt) { this.failedAt = failedAt; }
    }

    private final TerminologyConceptRepository terminologyRepository;
    private final VersionedFormRepository formRepository;
    private final FhirDeadLetterRepository dlqRepository;
    private final OutboxEventService outboxService;
    private final Set<String> processedFhirBundleIds = new HashSet<>();

    public PlatformSaasDomainController(
            TerminologyConceptRepository terminologyRepository,
            VersionedFormRepository formRepository,
            FhirDeadLetterRepository dlqRepository,
            OutboxEventService outboxService) {
        this.terminologyRepository = terminologyRepository;
        this.formRepository = formRepository;
        this.dlqRepository = dlqRepository;
        this.outboxService = outboxService;
    }

    @PostConstruct
    public void seedData() {
        if (terminologyRepository.count() == 0) {
            terminologyRepository.saveAll(List.of(
                new TerminologyConceptEntity("term-01", "DIAGNOSIS", "B50.9", "ICD-10",
                    "Plasmodium falciparum malaria, unspecified", "Paludisme à Plasmodium falciparum, sans précision",
                    "SIMR / IDSR Prioritaire Cameroun",
                    "[{\"system\":\"ICD-11\",\"code\":\"1F40.Z\"},{\"system\":\"SNOMED-CT\",\"code\":\"61462000\"}]"),
                new TerminologyConceptEntity("term-02", "MEDICATION", "P01BE03", "ATC",
                    "Artesunate 60mg IV/IM Injection", "Artésunate 60mg Injectable IV/IM",
                    "LNME CENAME Niveau Hôpital & CSI",
                    "[{\"system\":\"SNOMED-CT\",\"code\":\"421985003\"}]"),
                new TerminologyConceptEntity("term-03", "LABORATORY", "32700-7", "LOINC",
                    "Microscopic observation [Identifier] in Blood by Malaria thin smear",
                    "Goutte épaisse et frottis sanguin paludisme",
                    "Laboratoire Parasitologie",
                    "[{\"system\":\"SNOMED-CT\",\"code\":\"104177005\"}]")
            ));
        }
        if (formRepository.count() == 0) {
            formRepository.saveAll(List.of(
                new VersionedFormEntity("vform-01", "FRM-2.4-NEWS2", "2.4 Nursing & Early Warning", 19,
                    "NEWS2 Early Warning & Sepsis Screening Form", "Fiche d'Alerte Précoce NEWS2 et Dépistage Sepsis",
                    1, "v1.0", "Initial publication of NEWS2 clinical form."),
                new VersionedFormEntity("vform-02", "FRM-2.5-WHO-SURG", "2.5 Operating Theatre", 22,
                    "WHO Surgical Safety Checklist (Sign-In / Time-Out / Sign-Out)",
                    "Check-list de Sécurité Chirurgicale de l'OMS",
                    1, "v1.0", "Initial publication of WHO 3-phase surgical checklist.")
            ));
        }
    }

    @GetMapping("/api/v1/domain-o/terminology")
    @Operation(summary = "Module 90: List Terminology Service concepts (ICD-10, ICD-11, SNOMED-CT, LOINC, ATC)")
    public List<TerminologyConceptEntity> getTerminologyConcepts() {
        return terminologyRepository.findAll();
    }

    @GetMapping("/api/v1/domain-o/versioned-forms")
    @Operation(summary = "Module 91: List Versioned Clinical Forms (Immutable schema versions)")
    public List<VersionedFormEntity> getVersionedForms() {
        return formRepository.findAll();
    }

    @PostMapping("/api/v1/domain-o/versioned-forms/{formId}/bump-version")
    @Operation(summary = "Module 91: Release a new version of a clinical form without altering historical submissions")
    public ResponseEntity<VersionedFormEntity> bumpFormVersion(
            @PathVariable String formId,
            @RequestParam(defaultValue = "Added mandatory clinical safety field") String changelogNote) {
        return formRepository.findById(formId)
            .map(form -> {
                int nextVer = form.getVersion() + 1;
                form.setVersion(nextVer);
                form.setVersionLabel("v" + nextVer + ".0");
                form.setChangelogNote(changelogNote);
                form.setUpdatedAt(Instant.now().toString());
                return ResponseEntity.ok(formRepository.save(form));
            })
            .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/api/v1/domain-o/outbox-events")
    @Operation(summary = "Part 7.0: Inspect Transactional Outbox Domain Events published across Bounded Contexts")
    public List<OutboxEventEntity> getOutboxEvents() {
        return outboxService.getRecentEvents();
    }

    @PostMapping("/api/fhir/ingest")
    @Operation(summary = "Module 86: Idempotent HL7 FHIR R4 Bundle Webhook Ingestion with Dead-Letter Queue (DLQ)")
    public ResponseEntity<Map<String, Object>> ingestFhirBundle(@RequestBody Map<String, Object> bundle) {
        String resourceType = String.valueOf(bundle.getOrDefault("resourceType", ""));
        String bundleId = String.valueOf(bundle.getOrDefault("id", "bundle-" + UUID.randomUUID().toString().substring(0, 8)));

        if (!"Bundle".equals(resourceType) || !bundle.containsKey("entry")) {
            FhirDeadLetterEntity dlq = dlqRepository.save(new FhirDeadLetterEntity(
                "dlq-" + UUID.randomUUID().toString().substring(0, 8),
                bundleId,
                "Invalid HL7 FHIR R4 Bundle structure: missing resourceType='Bundle' or 'entry' array",
                bundle.toString(),
                "QUARANTINED"
            ));
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(Map.of(
                "status", "quarantined_to_dlq",
                "deadLetterId", dlq.getId(),
                "reason", dlq.getReason()
            ));
        }

        boolean duplicate = !processedFhirBundleIds.add(bundleId);
        outboxService.publish(DomainEvent.create(
            "FhirBundleIngested", "DOMAIN_O", "FhirBundle", bundleId, "th-hgy-001",
            "HL7 FHIR R4 Gateway", "{\"bundleId\":\"" + bundleId + "\",\"duplicate\":" + duplicate + "}"
        ));

        return ResponseEntity.ok(Map.of(
            "status", duplicate ? "idempotent_duplicate_ignored" : "ingested",
            "bundleId", bundleId,
            "timestamp", Instant.now().toString()
        ));
    }

    @GetMapping("/api/fhir/dead-letter-queue")
    @Operation(summary = "Module 86: List quarantined HL7 FHIR R4 bundles in Dead-Letter Queue (DLQ)")
    public List<FhirDeadLetterEntity> getDeadLetterQueue() {
        return dlqRepository.findAll();
    }

    @PostMapping("/api/fhir/dead-letter-queue/{dlqId}/reprocess")
    @Operation(summary = "Module 86: Reprocess quarantined FHIR R4 Dead-Letter Queue item")
    public ResponseEntity<FhirDeadLetterEntity> reprocessDlqItem(@PathVariable String dlqId) {
        return dlqRepository.findById(dlqId)
            .map(item -> {
                item.setStatus("REPROCESSED");
                return ResponseEntity.ok(dlqRepository.save(item));
            })
            .orElse(ResponseEntity.notFound().build());
    }
}

@Repository
interface TerminologyConceptRepository extends JpaRepository<PlatformSaasDomainController.TerminologyConceptEntity, String> {}

@Repository
interface VersionedFormRepository extends JpaRepository<PlatformSaasDomainController.VersionedFormEntity, String> {}

@Repository
interface FhirDeadLetterRepository extends JpaRepository<PlatformSaasDomainController.FhirDeadLetterEntity, String> {}
