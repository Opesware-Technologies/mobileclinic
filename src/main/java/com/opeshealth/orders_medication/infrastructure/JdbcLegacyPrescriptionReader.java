package com.opeshealth.orders_medication.infrastructure;

import com.opeshealth.orders_medication.application.RxLegacyMigrationService.LegacyDoc;
import com.opeshealth.orders_medication.application.RxLegacyMigrationService.LegacyReader;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/** Reads the two old generic JSON tables of THIS module (V4000). The table name comes from a fixed whitelist, never from input. */
public class JdbcLegacyPrescriptionReader implements LegacyReader {
    private final JdbcTemplate jdbc;

    public JdbcLegacyPrescriptionReader(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public List<LegacyDoc> read(String tenantId, String source, String afterId, int limit) {
        String table = switch (source) {
            case "prescriptions" -> "orders_medication.prescriptions";
            case "medication_orders" -> "orders_medication.medication_orders";
            default -> throw new IllegalArgumentException("unknown legacy source");
        };
        return jdbc.query("select id, facility_id, data::text as data from " + table + " where tenant_id = ? and id > ? order by id limit ?",
                (rs, n) -> new LegacyDoc(rs.getString("id"), rs.getString("facility_id"), rs.getString("data")), tenantId, afterId == null ? "" : afterId, limit);
    }
}
