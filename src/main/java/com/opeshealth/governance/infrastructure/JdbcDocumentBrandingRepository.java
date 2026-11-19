package com.opeshealth.governance.infrastructure;

import com.opeshealth.governance.application.DocumentBrandingService.Branding;
import com.opeshealth.governance.application.DocumentBrandingService.Repository;
import java.sql.Timestamp;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC adapter of the document letterhead; runs inside the tenant-scoped transaction (RLS). */
public class JdbcDocumentBrandingRepository implements Repository {
    private final JdbcTemplate jdbc;

    public JdbcDocumentBrandingRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Optional<Branding> find(String t, String f) {
        return jdbc.query("select facility_id, organisation_name, facility_name, address, phone, email, tax_id, registration_id, logo_data_url, watermark_text, updated_at, updated_by, version "
                + "from governance.document_branding where tenant_id = ? and facility_id = ?", (rs, n) -> new Branding(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10), rs.getTimestamp(11).toInstant(), rs.getString(12), rs.getLong(13)), t, f)
                .stream().findFirst();
    }

    @Override
    public Optional<String> tenantName(String t) {
        return jdbc.queryForList("select display_name from platform.tenants where tenant_id = ?", String.class, t).stream().findFirst();
    }

    @Override
    public Optional<String> facilityName(String t, String f) {
        return jdbc.queryForList("select display_name from platform.facilities where tenant_id = ? and facility_id = ?", String.class, t, f).stream().findFirst();
    }

    @Override
    public void insert(String t, Branding b) {
        jdbc.update("insert into governance.document_branding (tenant_id, facility_id, organisation_name, facility_name, address, phone, email, tax_id, registration_id, logo_data_url, "
                + "watermark_text, updated_at, updated_by, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, b.facilityId(), b.organisationName(), b.facilityName(), b.address(), b.phone(),
                b.email(), b.taxId(), b.registrationId(), b.logoDataUrl(), b.watermarkText(), Timestamp.from(b.updatedAt()), b.updatedBy(), b.version());
    }

    @Override
    public boolean update(String t, Branding b, long expected) {
        return jdbc.update("update governance.document_branding set organisation_name = ?, facility_name = ?, address = ?, phone = ?, email = ?, tax_id = ?, registration_id = ?, "
                + "logo_data_url = ?, watermark_text = ?, updated_at = ?, updated_by = ?, version = ? where tenant_id = ? and facility_id = ? and version = ?", b.organisationName(),
                b.facilityName(), b.address(), b.phone(), b.email(), b.taxId(), b.registrationId(), b.logoDataUrl(), b.watermarkText(), Timestamp.from(b.updatedAt()), b.updatedBy(),
                b.version(), t, b.facilityId(), expected) == 1;
    }
}
