package com.opeshealth.hospital_operations.infrastructure;

import com.opeshealth.hospital_operations.application.FacilityAccountRepository;
import com.opeshealth.hospital_operations.domain.FacilityAccount.Profile;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC adapter of the facility account profile; runs inside the tenant-scoped transaction (RLS). */
public class JdbcFacilityAccountRepository implements FacilityAccountRepository {
    private static final String COLS = "facility_name, legal_entity_name, min_sante_code, facility_category, region, health_district, physical_address, gps_lat, gps_lng, director_name, "
            + "director_phone, emergency_hotline, operating_hours, total_bed_capacity, active_ambulances, license_number, license_valid_until, dhis2_org_unit_code, "
            + "sync_interval_minutes, currency, onboarding_status, version, updated_at, updated_by";

    private final JdbcTemplate jdbc;

    public JdbcFacilityAccountRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Optional<Profile> find(String tenantId) {
        return jdbc.query("select " + COLS + " from hospital_operations.facility_account where tenant_id = ?", (rs, i) -> map(rs), tenantId).stream().findFirst();
    }

    @Override
    public void insert(String tenantId, Profile p) {
        jdbc.update("insert into hospital_operations.facility_account (tenant_id, " + COLS + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", args(tenantId, p, null));
    }

    @Override
    public boolean update(String tenantId, Profile p, long expectedVersion) {
        return jdbc.update("update hospital_operations.facility_account set facility_name = ?, legal_entity_name = ?, min_sante_code = ?, facility_category = ?, region = ?, "
                + "health_district = ?, physical_address = ?, gps_lat = ?, gps_lng = ?, director_name = ?, director_phone = ?, emergency_hotline = ?, operating_hours = ?, "
                + "total_bed_capacity = ?, active_ambulances = ?, license_number = ?, license_valid_until = ?, dhis2_org_unit_code = ?, sync_interval_minutes = ?, currency = ?, "
                + "onboarding_status = ?, version = ?, updated_at = ?, updated_by = ? where tenant_id = ? and version = ?", args(null, p, new Object[] {tenantId, expectedVersion})) == 1;
    }

    private static Object[] args(String leadingTenant, Profile p, Object[] trailing) {
        Object[] v = {p.facilityName(), p.legalEntityName(), p.minSanteCode(), p.facilityCategory(), p.region(), p.healthDistrict(), p.physicalAddress(), p.gpsLat(), p.gpsLng(),
                p.directorName(), p.directorPhone(), p.emergencyHotline(), p.operatingHours(), p.totalBedCapacity(), p.activeAmbulances(), p.licenseNumber(), p.licenseValidUntil(),
                p.dhis2OrgUnitCode(), p.syncIntervalMinutes(), p.currency(), p.onboardingStatus(), p.version(), Timestamp.from(p.updatedAt()), p.updatedBy()};
        java.util.List<Object> out = new java.util.ArrayList<>();
        if (leadingTenant != null) out.add(leadingTenant);
        out.addAll(java.util.Arrays.asList(v));
        if (trailing != null) out.addAll(java.util.Arrays.asList(trailing));
        return out.toArray();
    }

    private static Profile map(ResultSet rs) throws SQLException {
        return new Profile(rs.getString("facility_name"), rs.getString("legal_entity_name"), rs.getString("min_sante_code"), rs.getString("facility_category"), rs.getString("region"),
                rs.getString("health_district"), rs.getString("physical_address"), rs.getObject("gps_lat", Double.class), rs.getObject("gps_lng", Double.class),
                rs.getString("director_name"), rs.getString("director_phone"), rs.getString("emergency_hotline"), rs.getString("operating_hours"),
                rs.getObject("total_bed_capacity", Integer.class), rs.getObject("active_ambulances", Integer.class), rs.getString("license_number"), rs.getString("license_valid_until"),
                rs.getString("dhis2_org_unit_code"), rs.getObject("sync_interval_minutes", Integer.class), rs.getString("currency"), rs.getString("onboarding_status"),
                rs.getLong("version"), rs.getTimestamp("updated_at").toInstant(), rs.getString("updated_by"));
    }
}
