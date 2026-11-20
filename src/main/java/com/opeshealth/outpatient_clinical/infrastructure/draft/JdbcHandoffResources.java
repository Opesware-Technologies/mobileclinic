package com.opeshealth.outpatient_clinical.infrastructure.draft;

import com.opeshealth.platform.application.handoff.HandoffResources;
import com.opeshealth.platform.domain.TenantContext;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The platform handoff's view of outpatient resources: facility (and owner, for a draft) of an encounter / treatment draft, a recorded encounter or a progress
 * note. Runs in the caller's tenant transaction (forced RLS); the platform checks facility access with the result.
 */
public class JdbcHandoffResources implements HandoffResources {
    private final JdbcTemplate jdbc;

    public JdbcHandoffResources(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Optional<Resolved> resolve(TenantContext ctx, String type, String id) {
        String t = ctx.tenantId();
        switch (type) {
            case "encounter", "treatment" -> {
                var d = jdbc.query("select facility_id, owner_actor from outpatient_clinical.clinical_draft where tenant_id = ? and kind = ? and id = ? and status = 'open'",
                        (rs, n) -> new Resolved(rs.getString(1), rs.getString(2)), t, type, id).stream().findFirst();
                if (d.isPresent() || "treatment".equals(type)) return d;
                return jdbc.query("select facility_id from outpatient_clinical.encounter where tenant_id = ? and id = ?", (rs, n) -> new Resolved(rs.getString(1), null), t, id)
                        .stream().findFirst();
            }
            case "progress_note" -> {
                return jdbc.query("select facility_id from outpatient_clinical.progress_note where tenant_id = ? and id = ?", (rs, n) -> new Resolved(rs.getString(1), null), t, id)
                        .stream().findFirst();
            }
            default -> { return Optional.empty(); }
        }
    }
}
