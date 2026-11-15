package com.opeshealth;

import com.opeshealth.patient_access.application.ClinicNumberFormat;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.infrastructure.JdbcPatientRepository;
import com.opeshealth.patient_access.infrastructure.OutboxPatientEvents;
import com.opeshealth.platform.api.ClinicalRecordProblemAdvice;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.records.ClinicalRecordService;
import com.opeshealth.platform.application.records.ClinicalRecordSpec;
import com.opeshealth.platform.application.records.RecordEvents;
import com.opeshealth.platform.application.records.RecordPatients;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.infrastructure.persistence.JdbcClinicalRecordStore;
import com.opeshealth.platform.infrastructure.persistence.JdbcIdempotencyKeys;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.platform.infrastructure.persistence.RlsTenantScopedTransactions;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import org.flywaydb.core.Flyway;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Test fixture for the Pass 11a generic clinical record modules: embedded PostgreSQL with every migration, the app connected as a NOBYPASSRLS login. */
public final class ClinicalRecordsDb implements AutoCloseable {
    public static final JsonMapper JSON = JsonMapper.builder().build();
    public final EmbeddedPostgres pg;
    public final JdbcTemplate app;
    public final RlsTenantScopedTransactions tx;
    public final PatientService patients;
    public final JdbcTenantFeatureFlags flags;
    private final Clock clock = Clock.systemUTC();

    public ClinicalRecordsDb(String tenantPrefix, String... flagsOnFirstTenant) throws Exception {
        pg = EmbeddedPostgres.builder().start();
        List<String> locations = new ArrayList<>();
        java.io.File root = new java.io.File(ClinicalRecordsDb.class.getResource("/db/migration").toURI());
        for (java.io.File d : java.util.Objects.requireNonNull(root.listFiles(java.io.File::isDirectory))) locations.add("classpath:db/migration/" + d.getName());
        Flyway.configure().dataSource(pg.getPostgresDatabase()).locations(locations.toArray(new String[0])).load().migrate();
        try (Connection c = pg.getPostgresDatabase().getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE cr_login LOGIN PASSWORD 'x' IN ROLE opes_app NOSUPERUSER NOBYPASSRLS");
            s.execute("INSERT INTO platform.tenants (tenant_id, display_name) SELECT '" + tenantPrefix + "' || g, 'T' || g FROM generate_series(1, 6) g");
            for (String f : flagsOnFirstTenant) s.execute("INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES ('" + tenantPrefix + "1','" + f + "',true)");
        }
        DriverManagerDataSource ds = new DriverManagerDataSource(pg.getJdbcUrl("cr_login", "postgres"), "cr_login", "x");
        app = new JdbcTemplate(ds);
        tx = new RlsTenantScopedTransactions(new DataSourceTransactionManager(ds), app);
        flags = new JdbcTenantFeatureFlags(tx, app);
        patients = new PatientService(tx, new JdbcPatientRepository(app), new OutboxPatientEvents(app), ClinicNumberFormat.legacy(clock), clock);
    }

    /** Builds the service exactly as the module configuration does, over the module's own PatientDirectory adapter and outbox. */
    public ClinicalRecordService service(ClinicalRecordSpec spec, BiFunction<TenantContext, String, Optional<PatientSummary>> dir, RecordEvents events) {
        RecordPatients p = (ctx, id) -> dir.apply(ctx, id).map(s -> new RecordPatients.Located(s.id(), s.facilityId()));
        return new ClinicalRecordService(spec, tx, new JdbcClinicalRecordStore(app), p, events, new JdbcIdempotencyKeys(app), clock);
    }

    public static MockMvc mvc(Object... controllers) {
        return MockMvcBuilders.standaloneSetup(controllers).setControllerAdvice(new ClinicalRecordProblemAdvice()).build();
    }

    public static TenantContext ctx(String tenant, String role, String... fac) { return new TenantContext(tenant, Set.of(fac), "u-" + role, Set.of(role), false); }

    public static void as(String tenant, String role, String... fac) { TenantContextHolder.set(ctx(tenant, role, fac)); }

    public Patient patient(String tenant, String facility, String name) {
        return patients.register(ctx(tenant, "admin", facility), facility, new Patient(null, null, null, null, name, 1, Patient.Gender.FEMALE, "+237600000011", "V", null, null, null, null, List.of(), List.of(), null, null, 0));
    }

    public int count(TenantContext c, String sql) { return tx.execute(c, () -> app.queryForObject(sql, Integer.class)); }

    public static JsonNode json(String s) { return JSON.readTree(s); }

    public static JsonNode body(ResultActions a) throws Exception { return JSON.readTree(a.andReturn().getResponse().getContentAsString()); }

    public static RequestBuilder jsonPost(String url, String body, String key) {
        var r = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) r.header("Idempotency-Key", key);
        return r;
    }

    @Override
    public void close() throws Exception { pg.close(); }
}
