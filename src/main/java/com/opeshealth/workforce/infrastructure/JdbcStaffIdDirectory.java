package com.opeshealth.workforce.infrastructure;

import com.opeshealth.workforce.application.StaffIdDirectory;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Pre-authentication lookup through the SECURITY DEFINER function {@code workforce.staff_login_subject(tenant, staffId)} (V60580): it returns only the linked Keycloak
 * subject. No RLS policy opens staff_employee / employee_login_link to the application role.
 */
public class JdbcStaffIdDirectory implements StaffIdDirectory {
    private static final Pattern TENANT = Pattern.compile("^[A-Za-z0-9_.-]{1,64}$");
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public JdbcStaffIdDirectory(JdbcTemplate jdbc, PlatformTransactionManager tm) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(tm);
    }

    @Override
    public Optional<StaffLogin> resolve(String tenantId, String raw) {
        String staffId = StaffIdDirectory.normalise(raw);
        String tenant = tenantId == null ? null : tenantId.strip();
        if (staffId == null || tenant == null || !TENANT.matcher(tenant).matches()) return Optional.empty();
        String subject = tx.execute(s -> jdbc.queryForObject("select workforce.staff_login_subject(?, ?)", String.class, tenant, staffId));
        return subject == null ? Optional.empty() : Optional.of(new StaffLogin(tenant, staffId, subject));
    }
}
