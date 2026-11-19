package com.opeshealth.orders_medication.infrastructure;

import com.opeshealth.orders_medication.application.ProductIdentifierRepository;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** JDBC adapter of {@link ProductIdentifierRepository}; the tenant is in every predicate and bound by RLS. */
public class JdbcProductIdentifierRepository implements ProductIdentifierRepository {
    private static final String COLS = "id, facility_id, item_name, kind, value, created_by, created_at";
    private static final RowMapper<Identifier> MAP = (rs, i) -> new Identifier(rs.getString("id"), rs.getString("facility_id"), rs.getString("item_name"), rs.getString("kind"), rs.getString("value"),
            rs.getString("created_by"), rs.getTimestamp("created_at").toInstant());
    private final JdbcTemplate jdbc;

    public JdbcProductIdentifierRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void insert(String t, Identifier i) {
        jdbc.update("insert into orders_medication.product_identifier (tenant_id, " + COLS + ") values (?,?,?,?,?,?,?,?)", t, i.id(), i.facilityId(), i.itemName(), i.kind(), i.value(), i.createdBy(),
                Timestamp.from(i.createdAt()));
    }

    @Override
    public Optional<Identifier> findBarcode(String t, Set<String> scope, String barcode) {
        List<Object> args = new ArrayList<>(List.of(t, barcode));
        String where = "where tenant_id = ? and kind = 'barcode' and value = ?";
        if (!scope.contains("*")) {
            if (scope.isEmpty()) return Optional.empty();
            where += " and facility_id in (" + String.join(",", java.util.Collections.nCopies(scope.size(), "?")) + ")";
            args.addAll(scope);
        }
        return jdbc.query("select " + COLS + " from orders_medication.product_identifier " + where + " order by facility_id limit 1", MAP, args.toArray()).stream().findFirst();
    }

    @Override
    public List<Identifier> forItem(String t, String facilityId, String itemName) {
        return jdbc.query("select " + COLS + " from orders_medication.product_identifier where tenant_id = ? and facility_id = ? and lower(item_name) = lower(?) order by kind, value", MAP, t, facilityId, itemName);
    }

    @Override
    public Optional<Identifier> find(String t, String facilityId, String itemName, String kind, String value) {
        return jdbc.query("select " + COLS + " from orders_medication.product_identifier where tenant_id = ? and facility_id = ? and lower(item_name) = lower(?) and kind = ? and value = ?", MAP,
                t, facilityId, itemName, kind, value).stream().findFirst();
    }
}
