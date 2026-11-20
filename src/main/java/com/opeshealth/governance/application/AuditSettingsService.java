package com.opeshealth.governance.application;

import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.domain.AuditEntries.Extra;
import com.opeshealth.governance.domain.AuditEntries.Status;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/** Per-tenant audit display settings (governance.audit_settings). Read: admin, auditor; change: admin, If-Match version (0 = never set), audited. */
public class AuditSettingsService {
    public static final Set<String> CHANGE_ROLES = Set.of("admin");
    public record Settings(boolean patientAccessLogVisible, String updatedBy, Instant updatedAt, int version) {
        public static final Settings DEFAULT = new Settings(false, null, null, 0);
    }

    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final Clock clock;

    public AuditSettingsService(TenantScopedTransactions tx, JdbcTemplate jdbc, AuditService audit, Clock clock) { this.tx = tx; this.jdbc = jdbc; this.audit = audit; this.clock = clock; }

    public Settings get(TenantContext ctx) {
        audit.requireActivityRole(ctx);
        return tx.execute(ctx, () -> load(ctx.tenantId()));
    }

    /** No role check: used by the patient portal and other internal callers to read the switch. */
    public boolean patientAccessLogVisible(TenantContext ctx) { return tx.execute(ctx, () -> load(ctx.tenantId()).patientAccessLogVisible()); }

    public void requireChange(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(CHANGE_ROLES::contains)) throw new GovernanceException(Kind.FORBIDDEN, "role not permitted");
    }

    public Settings put(TenantContext ctx, int version, Boolean patientAccessLogVisible) {
        requireChange(ctx);
        if (patientAccessLogVisible == null) throw new GovernanceException(Kind.INVALID, "patientAccessLogVisible is required");
        return tx.execute(ctx, () -> {
            Settings cur = load(ctx.tenantId());
            if (cur.version() != version) throw new GovernanceException(Kind.VERSION_CONFLICT, "If-Match version is stale");
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            jdbc.update("insert into governance.audit_settings (tenant_id, patient_access_log_visible, updated_by, updated_at, version) values (?,?,?,?,?) on conflict (tenant_id) do update set "
                    + "patient_access_log_visible = excluded.patient_access_log_visible, updated_by = excluded.updated_by, updated_at = excluded.updated_at, version = excluded.version",
                    ctx.tenantId(), patientAccessLogVisible, ctx.actorId(), Timestamp.from(now), version + 1);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "audit-settings", "Audit settings changed", Status.SUCCESS,
                    new Extra("{\"patientAccessLogVisible\":" + cur.patientAccessLogVisible() + "}", "{\"patientAccessLogVisible\":" + patientAccessLogVisible + "}", null, null, null, null));
            return new Settings(patientAccessLogVisible, ctx.actorId(), now, version + 1);
        });
    }

    private Settings load(String tenantId) {
        return jdbc.query("select patient_access_log_visible, updated_by, updated_at, version from governance.audit_settings where tenant_id = ?",
                (rs, i) -> new Settings(rs.getBoolean(1), rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getInt(4)), tenantId).stream().findFirst().orElse(Settings.DEFAULT);
    }
}
