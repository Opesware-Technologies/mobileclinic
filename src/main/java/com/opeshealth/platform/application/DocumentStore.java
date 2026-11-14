package com.opeshealth.platform.application;

import com.opeshealth.platform.application.DocumentStoreException.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Generic tenant-scoped versioned document store used by domain modules. Each module owns its own schema/tables;
 * identifiers are validated (never user-supplied). RLS enforces tenant; facility access is enforced here.
 * Creates/updates emit an outbox event in the SAME transaction. Create supports Idempotency-Key.
 */
public class DocumentStore {

    private static final Pattern IDENT = Pattern.compile("[a-z][a-z0-9_]{0,62}");

    public record Doc(String id, String facilityId, long version, String dataJson, String createdAt, String updatedAt) {}

    public record Page(List<Doc> items, String nextCursor) {}

    /** A resource owned by one module: schema + table + event naming. */
    public record Resource(String module, String schema, String table, String aggregate) {
        public Resource {
            for (String s : new String[] {schema, table}) {
                if (!IDENT.matcher(s).matches()) throw new IllegalArgumentException("invalid identifier " + s);
            }
        }

        String qualified() {
            return schema + "." + table;
        }
    }

    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;

    public DocumentStore(TenantScopedTransactions tx, JdbcTemplate jdbc) {
        this.tx = tx;
        this.jdbc = jdbc;
    }

    public Doc create(TenantContext ctx, Resource r, String id, String facilityId, String dataJson, String idempotencyKey) {
        requireFacility(ctx, facilityId);
        String newId = id == null || id.isBlank() ? UUID.randomUUID().toString() : id;
        if (!newId.matches("[A-Za-z0-9_-]{1,120}")) throw new DocumentStoreException(Kind.INVALID, "invalid id");
        try {
            return createIn(ctx, r, newId, facilityId, dataJson, idempotencyKey);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            // D291: an existing client-supplied id (or a concurrent replay of the same Idempotency-Key) is a conflict, never a 500 or a SQL message
            throw new DocumentStoreException(Kind.IDEMPOTENCY_CONFLICT, "a record with this id already exists");
        }
    }

    private Doc createIn(TenantContext ctx, Resource r, String newId, String facilityId, String dataJson, String idempotencyKey) {
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null) {
                hash = sha256(r.qualified() + "|" + newId + "|" + facilityId + "|" + dataJson);
                List<String[]> prior = jdbc.query(
                        "select request_hash, response_body->>'id' from platform.idempotency_keys where idempotency_key = ?",
                        (rs, i) -> new String[] {rs.getString(1), rs.getString(2)}, idempotencyKey);
                if (!prior.isEmpty()) {
                    if (!prior.get(0)[0].equals(hash)) {
                        throw new DocumentStoreException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    }
                    return load(r, prior.get(0)[1]);
                }
            }
            jdbc.update("insert into " + r.qualified() + " (tenant_id, id, facility_id, version, data) values (?, ?, ?, 1, ?::jsonb)",
                    ctx.tenantId(), newId, facilityId, dataJson);
            emit(ctx, r, facilityId, newId, "created", dataJson);
            if (idempotencyKey != null) {
                jdbc.update("insert into platform.idempotency_keys (tenant_id, idempotency_key, request_hash, response_status, response_body) "
                        + "values (?, ?, ?, 201, ?::jsonb)", ctx.tenantId(), idempotencyKey, hash, "{\"id\":\"" + newId + "\"}");
            }
            return load(r, newId);
        });
    }

    public Doc get(TenantContext ctx, Resource r, String id) {
        return tx.execute(ctx, () -> {
            Doc d = load(r, id);
            requireFacility(ctx, d.facilityId());
            return d;
        });
    }

    public Page list(TenantContext ctx, Resource r, String cursor, int limit) {
        int n = Math.max(1, Math.min(limit, 500));
        return tx.execute(ctx, () -> {
            List<Doc> out = new ArrayList<>();
            String after = cursor == null ? "" : cursor;
            String lastScanned = after;
            boolean more = true;
            while (out.size() < n && more) {
                List<Doc> batch = jdbc.query("select id, facility_id, version, data::text, created_at::text, updated_at::text from "
                                + r.qualified() + " where id > ? order by id limit ?", (rs, i) -> doc(rs), lastScanned, n);
                if (batch.isEmpty()) break;
                for (Doc d : batch) {
                    lastScanned = d.id();
                    if (ctx.canAccessFacility(d.facilityId()) && out.size() < n) out.add(d);
                }
                more = batch.size() == n;
                if (out.size() >= n) break;
            }
            String next = out.size() == n && !out.isEmpty() ? out.get(out.size() - 1).id() : null;
            return new Page(out, next);
        });
    }

    public Doc update(TenantContext ctx, Resource r, String id, long expectedVersion, String dataJson) {
        return tx.execute(ctx, () -> {
            Doc cur = lockLoad(r, id);
            requireFacility(ctx, cur.facilityId());
            if (cur.version() != expectedVersion) {
                throw new DocumentStoreException(Kind.VERSION_CONFLICT, "expected version " + expectedVersion + " but is " + cur.version());
            }
            jdbc.update("update " + r.qualified() + " set data = ?::jsonb, version = version + 1, updated_at = now() where id = ?",
                    dataJson, id);
            emit(ctx, r, cur.facilityId(), id, "updated", dataJson);
            return load(r, id);
        });
    }

    private Doc load(Resource r, String id) {
        List<Doc> l = jdbc.query("select id, facility_id, version, data::text, created_at::text, updated_at::text from "
                + r.qualified() + " where id = ?", (rs, i) -> doc(rs), id);
        if (l.isEmpty()) throw new DocumentStoreException(Kind.NOT_FOUND, "not found");
        return l.get(0);
    }

    private Doc lockLoad(Resource r, String id) {
        List<Doc> l = jdbc.query("select id, facility_id, version, data::text, created_at::text, updated_at::text from "
                + r.qualified() + " where id = ? for update", (rs, i) -> doc(rs), id);
        if (l.isEmpty()) throw new DocumentStoreException(Kind.NOT_FOUND, "not found");
        return l.get(0);
    }

    private static Doc doc(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Doc(rs.getString(1), rs.getString(2), rs.getLong(3), rs.getString(4), rs.getString(5), rs.getString(6));
    }

    private void emit(TenantContext ctx, Resource r, String facilityId, String id, String verb, String dataJson) {
        jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) "
                        + "values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                UUID.randomUUID(), ctx.tenantId(), facilityId, r.aggregate(), id, r.module() + "." + r.aggregate() + "." + verb, dataJson);
    }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) {
            throw new DocumentStoreException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        }
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
