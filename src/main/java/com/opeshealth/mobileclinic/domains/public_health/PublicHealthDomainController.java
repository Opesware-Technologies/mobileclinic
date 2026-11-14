package com.opeshealth.mobileclinic.domains.public_health;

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
 * Domain G: Public, Community & Special-Setting Health (Modules 37–44, 96–98)
 * - 37: Chronic Disease & Population Registry
 * - 38: Occupational & Corporate Health
 * - 39: Travel Medicine & International Vaccination (Yellow Fever ICVP)
 * - 40: Public Health Surveillance & Outbreak Response (IDSR / SIMR weekly alerts)
 * - 41: ★ National Vertical Programmes (HIV/ART, TB DOTS, Malaria, Hepatitis)
 * - 42: ★ Forensic Medicine, Medico-Legal & Sexual Assault (SANE)
 * - 43: ★ Community Health Worker (CHW) & Outreach
 * - 44: ★ Immunisation & Cold-Chain Management (EPI)
 * - 96: ★ Long-Term Care, Nursing Home & Assisted Living
 * - 97: ★ School, University & Camp Health
 * - 98: ★ Correctional & Detainee Health
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.legacy.enabled", havingValue = "true", matchIfMissing = true)
@RestController
@RequestMapping("/api/v1/domain-g")
@CrossOrigin(origins = "*")
@Tag(name = "Domain G — Public Health, EPI, Vertical Programmes & Special Settings (Modules 37–44, 96–98)")
public class PublicHealthDomainController {

    @Entity
    @Table(name = "dom_g_idsr_surveillance")
    public static class IdsrSurveillanceAlertEntity {
        @Id
        private String id;
        private String epidemiologicalWeek;
        private String healthDistrict;
        private String region;
        private String notifiableDisease; // CHOLERA, MEASLES, YELLOW_FEVER, MENINGITIS, NEONATAL_TETANUS
        private Integer suspectedCases;
        private Integer confirmedCases;
        private Integer deaths;
        private Boolean dhis2Synced;
        private String reportedAt;

        public IdsrSurveillanceAlertEntity() {}

        public IdsrSurveillanceAlertEntity(String id, String epidemiologicalWeek, String healthDistrict,
                                           String region, String notifiableDisease, Integer suspectedCases,
                                           Integer confirmedCases, Integer deaths, Boolean dhis2Synced) {
            this.id = id;
            this.epidemiologicalWeek = epidemiologicalWeek;
            this.healthDistrict = healthDistrict;
            this.region = region;
            this.notifiableDisease = notifiableDisease;
            this.suspectedCases = suspectedCases;
            this.confirmedCases = confirmedCases;
            this.deaths = deaths;
            this.dhis2Synced = dhis2Synced;
            this.reportedAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getEpidemiologicalWeek() { return epidemiologicalWeek; }
        public void setEpidemiologicalWeek(String epidemiologicalWeek) { this.epidemiologicalWeek = epidemiologicalWeek; }
        public String getHealthDistrict() { return healthDistrict; }
        public void setHealthDistrict(String healthDistrict) { this.healthDistrict = healthDistrict; }
        public String getRegion() { return region; }
        public void setRegion(String region) { this.region = region; }
        public String getNotifiableDisease() { return notifiableDisease; }
        public void setNotifiableDisease(String notifiableDisease) { this.notifiableDisease = notifiableDisease; }
        public Integer getSuspectedCases() { return suspectedCases; }
        public void setSuspectedCases(Integer suspectedCases) { this.suspectedCases = suspectedCases; }
        public Integer getConfirmedCases() { return confirmedCases; }
        public void setConfirmedCases(Integer confirmedCases) { this.confirmedCases = confirmedCases; }
        public Integer getDeaths() { return deaths; }
        public void setDeaths(Integer deaths) { this.deaths = deaths; }
        public Boolean getDhis2Synced() { return dhis2Synced; }
        public void setDhis2Synced(Boolean dhis2Synced) { this.dhis2Synced = dhis2Synced; }
        public String getReportedAt() { return reportedAt; }
        public void setReportedAt(String reportedAt) { this.reportedAt = reportedAt; }
    }

    @Entity
    @Table(name = "dom_g_epi_cold_chain")
    public static class EpiColdChainLogEntity {
        @Id
        private String id;
        private String fridgeCode;
        private String vaccineAntigen; // BCG, PENTA, OPV, MEASLES_RUBELLA, YELLOW_FEVER
        private Double tempCelsius;
        private String vvmStage; // STAGE_1_OK, STAGE_2_USE_FIRST, STAGE_3_DISCARD
        private Integer stockDoses;
        private String recordedAt;

        public EpiColdChainLogEntity() {}

        public EpiColdChainLogEntity(String id, String fridgeCode, String vaccineAntigen,
                                     Double tempCelsius, String vvmStage, Integer stockDoses) {
            this.id = id;
            this.fridgeCode = fridgeCode;
            this.vaccineAntigen = vaccineAntigen;
            this.tempCelsius = tempCelsius;
            this.vvmStage = vvmStage;
            this.stockDoses = stockDoses;
            this.recordedAt = Instant.now().toString();
        }

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getFridgeCode() { return fridgeCode; }
        public void setFridgeCode(String fridgeCode) { this.fridgeCode = fridgeCode; }
        public String getVaccineAntigen() { return vaccineAntigen; }
        public void setVaccineAntigen(String vaccineAntigen) { this.vaccineAntigen = vaccineAntigen; }
        public Double getTempCelsius() { return tempCelsius; }
        public void setTempCelsius(Double tempCelsius) { this.tempCelsius = tempCelsius; }
        public String getVvmStage() { return vvmStage; }
        public void setVvmStage(String vvmStage) { this.vvmStage = vvmStage; }
        public Integer getStockDoses() { return stockDoses; }
        public void setStockDoses(Integer stockDoses) { this.stockDoses = stockDoses; }
        public String getRecordedAt() { return recordedAt; }
        public void setRecordedAt(String recordedAt) { this.recordedAt = recordedAt; }
    }

    private final IdsrSurveillanceRepository idsrRepository;
    private final EpiColdChainRepository epiRepository;

    public PublicHealthDomainController(
            IdsrSurveillanceRepository idsrRepository,
            EpiColdChainRepository epiRepository) {
        this.idsrRepository = idsrRepository;
        this.epiRepository = epiRepository;
    }

    @PostConstruct
    public void seedData() {
        if (idsrRepository.count() == 0) {
            idsrRepository.saveAll(List.of(
                new IdsrSurveillanceAlertEntity("idsr-01", "2026-W45", "District de Santé de Bonassama",
                    "Littoral", "CHOLERA", 4, 1, 0, true),
                new IdsrSurveillanceAlertEntity("idsr-02", "2026-W45", "District de Santé de Maroua Urbain",
                    "Far North", "MEASLES", 7, 3, 0, true)
            ));
        }
        if (epiRepository.count() == 0) {
            epiRepository.saveAll(List.of(
                new EpiColdChainLogEntity("epi-01", "SOLAR-FRIDGE-PEV-01", "PENTA (DTP-HepB-Hib)", 4.2, "STAGE_1_OK", 420),
                new EpiColdChainLogEntity("epi-02", "SOLAR-FRIDGE-PEV-02", "YELLOW_FEVER (VAA)", 3.9, "STAGE_1_OK", 185)
            ));
        }
    }

    @GetMapping("/idsr-alerts")
    @Operation(summary = "Module 40 & 41: Weekly IDSR (SIMR) Notifiable Disease Surveillance & DHIS2 Sync Status")
    public List<IdsrSurveillanceAlertEntity> getIdsrAlerts() {
        return idsrRepository.findAll();
    }

    @PostMapping("/idsr-alerts")
    @Operation(summary = "Module 40: Submit weekly IDSR / SIMR epidemiological surveillance report")
    public ResponseEntity<IdsrSurveillanceAlertEntity> createIdsrAlert(@RequestBody IdsrSurveillanceAlertEntity alert) {
        if (alert.getId() == null) alert.setId("idsr-" + UUID.randomUUID().toString().substring(0, 6));
        alert.setReportedAt(Instant.now().toString());
        return ResponseEntity.status(HttpStatus.CREATED).body(idsrRepository.save(alert));
    }

    @GetMapping("/epi-cold-chain")
    @Operation(summary = "Module 44: EPI Vaccine Cold-Chain Telemetry & Vaccine Vial Monitor (VVM) Status")
    public List<EpiColdChainLogEntity> getEpiColdChain() {
        return epiRepository.findAll();
    }
}

@Repository
interface IdsrSurveillanceRepository extends JpaRepository<PublicHealthDomainController.IdsrSurveillanceAlertEntity, String> {}

@Repository
interface EpiColdChainRepository extends JpaRepository<PublicHealthDomainController.EpiColdChainLogEntity, String> {}
