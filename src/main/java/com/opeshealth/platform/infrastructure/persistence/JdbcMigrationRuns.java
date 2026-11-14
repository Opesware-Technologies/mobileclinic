package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

public class JdbcMigrationRuns implements MigrationRuns {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final JdbcTemplate jdbc;

    public JdbcMigrationRuns(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void save(String tenantId, String runId, String module, String facilityId, String actor, boolean dryRun, Reconciliation.Report report) {
        jdbc.update("insert into platform.migration_run (tenant_id, id, module, facility_id, actor, dry_run, report) values (?,?,?,?,?,?,?::jsonb)",
                tenantId, runId, module, facilityId, actor, dryRun, JSON.writeValueAsString(report));
    }
}
