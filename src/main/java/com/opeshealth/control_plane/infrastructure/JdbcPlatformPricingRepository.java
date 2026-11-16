package com.opeshealth.control_plane.infrastructure;

import com.opeshealth.control_plane.application.ControlPlaneRepository.DuplicateException;
import com.opeshealth.control_plane.application.ControlPlaneRepository.UnknownReferenceException;
import com.opeshealth.control_plane.application.PlatformPricingRepository;
import com.opeshealth.control_plane.domain.PlatformPricing.Price;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

/** Calls the SECURITY DEFINER functions of V34800 (owned by the NOLOGIN platform role). No catalogue table is reachable by the app role directly. */
public class JdbcPlatformPricingRepository implements PlatformPricingRepository {
    private final JdbcTemplate jdbc;

    public JdbcPlatformPricingRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static PriceRow row(ResultSet rs, boolean tenant) throws SQLException {
        Price p = new Price(tenant ? rs.getString("tenant_id") : null, rs.getString("kind"), rs.getString("code"), rs.getString("unit"), rs.getLong("amount"), rs.getString("currency"),
                rs.getDate("effective_from").toLocalDate(), rs.getBoolean("active"), rs.getString("note"));
        return new PriceRow(rs.getLong("id"), p, rs.getTimestamp("created_at").toInstant(), rs.getString("created_by"));
    }

    @Override
    public List<PriceRow> catalogue() {
        return jdbc.query("select * from platform.cp_list_price_items()", (rs, i) -> row(rs, false));
    }

    @Override
    public List<PriceRow> overrides(String tenantId) {
        return jdbc.query("select * from platform.cp_list_tenant_price_overrides(?)", (rs, i) -> row(rs, true), tenantId);
    }

    @Override
    public long addCatalogue(Price p, long approvalId) {
        try {
            Long id = jdbc.queryForObject("select platform.cp_apply_price_item(?, ?, ?, ?, ?, ?, ?, ?, ?)", Long.class, approvalId, p.kind(), p.code(), p.unit(), p.amount(), p.currency(), Date.valueOf(p.effectiveFrom()), p.active(), p.note());
            return id == null ? 0 : id;
        } catch (DuplicateKeyException e) {
            throw new DuplicateException("this item already has a price version with this effective date");
        }
    }

    @Override
    public long addOverride(Price p, long approvalId) {
        try {
            Long id = jdbc.queryForObject("select platform.cp_apply_tenant_price_override(?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", Long.class, approvalId, p.tenantId(), p.kind(), p.code(), p.unit(), p.amount(), p.currency(),
                    Date.valueOf(p.effectiveFrom()), p.active(), p.note());
            return id == null ? 0 : id;
        } catch (DuplicateKeyException e) {
            throw new DuplicateException("this tenant already has an override for this item with this effective date");
        } catch (DataIntegrityViolationException e) {
            throw new UnknownReferenceException("unknown tenant");
        }
    }

    @Override
    public List<ItemUseRow> itemUses(String tenantId) {
        return jdbc.query("select * from platform.cp_list_tenant_items(?)", (rs, i) -> new ItemUseRow(rs.getLong("id"), rs.getString("tenant_id"), rs.getString("kind"), rs.getString("code"),
                rs.getLong("quantity"), rs.getDate("effective_from").toLocalDate(), rs.getString("note"), rs.getTimestamp("created_at").toInstant(), rs.getString("created_by")), tenantId);
    }

    @Override
    public long addItemUse(String tenantId, String kind, String code, long quantity, java.time.LocalDate effectiveFrom, String note) {
        try {
            Long id = jdbc.queryForObject("select platform.cp_add_tenant_item(?, ?, ?, ?, ?, ?)", Long.class, tenantId, kind, code, quantity, Date.valueOf(effectiveFrom), note);
            return id == null ? 0 : id;
        } catch (DuplicateKeyException e) {
            throw new DuplicateException("this tenant already has this item with this effective date");
        } catch (DataIntegrityViolationException e) {
            throw new UnknownReferenceException("unknown tenant");
        }
    }
}
