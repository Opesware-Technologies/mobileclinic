package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.application.FacilityAccountService;
import com.opeshealth.hospital_operations.domain.FacilityAccount.Patch;
import com.opeshealth.hospital_operations.domain.FacilityAccount.Profile;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** The tenant's facility account profile (D591; flag api.hospital_operations, default OFF => 404). Singleton resource: GET and PUT (partial merge + expectedVersion). */
@RestController
@RequestMapping("/api/v1/hospital-operations/facility-account")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class FacilityAccountController extends OperationsApi {
    private final FacilityAccountService service;

    public FacilityAccountController(FacilityAccountService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    public record Gps(Double lat, Double lng) {}

    public record UpdateRequest(String facilityName, String legalEntityName, String minSanteCode, String facilityCategory, String region, String healthDistrict, String physicalAddress,
                                Gps gpsCoordinates, String directorName, String directorPhone, String emergencyHotline, String operatingHours, Integer totalBedCapacity,
                                Integer activeAmbulances, String licenseNumber, String licenseValidUntil, String dhis2OrgUnitCode, Integer syncIntervalMinutes, String currency,
                                String onboardingStatus, Long expectedVersion) {}

    public record View(String facilityName, String legalEntityName, String minSanteCode, String facilityCategory, String region, String healthDistrict, String physicalAddress,
                       Gps gpsCoordinates, String directorName, String directorPhone, String emergencyHotline, String operatingHours, Integer totalBedCapacity,
                       Integer activeAmbulances, String licenseNumber, String licenseValidUntil, String dhis2OrgUnitCode, Integer syncIntervalMinutes, String currency,
                       String onboardingStatus, long version, String updatedAt) {}

    @GetMapping
    public View get() { return view(service.get(gate())); }

    @PutMapping
    public View update(@RequestBody UpdateRequest r) {
        var ctx = gate();
        Patch p = r == null ? null : new Patch(r.facilityName(), r.legalEntityName(), r.minSanteCode(), r.facilityCategory(), r.region(), r.healthDistrict(), r.physicalAddress(),
                r.gpsCoordinates() == null ? null : r.gpsCoordinates().lat(), r.gpsCoordinates() == null ? null : r.gpsCoordinates().lng(), r.directorName(), r.directorPhone(),
                r.emergencyHotline(), r.operatingHours(), r.totalBedCapacity(), r.activeAmbulances(), r.licenseNumber(), r.licenseValidUntil(), r.dhis2OrgUnitCode(),
                r.syncIntervalMinutes(), r.currency(), r.onboardingStatus());
        return view(service.update(ctx, p, r == null ? null : r.expectedVersion()));
    }

    static View view(Profile p) {
        return new View(p.facilityName(), p.legalEntityName(), p.minSanteCode(), p.facilityCategory(), p.region(), p.healthDistrict(), p.physicalAddress(),
                p.gpsLat() == null ? null : new Gps(p.gpsLat(), p.gpsLng()), p.directorName(), p.directorPhone(), p.emergencyHotline(), p.operatingHours(), p.totalBedCapacity(),
                p.activeAmbulances(), p.licenseNumber(), p.licenseValidUntil(), p.dhis2OrgUnitCode(), p.syncIntervalMinutes(), p.currency(), p.onboardingStatus(), p.version(),
                p.updatedAt().toString());
    }
}
