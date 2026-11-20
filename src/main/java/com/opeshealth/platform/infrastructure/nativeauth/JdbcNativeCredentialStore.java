package com.opeshealth.platform.infrastructure.nativeauth;

import com.opeshealth.platform.application.nativeauth.NativeCredentialStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** JdbcTemplate adapter over platform.native_passkey / native_totp (V60560) and native_auth_failure (V60561). Lookups set the transaction-local key their narrow policy matches. */
public class JdbcNativeCredentialStore implements NativeCredentialStore {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate txt;

    public JdbcNativeCredentialStore(JdbcTemplate jdbc, PlatformTransactionManager tm) {
        this.jdbc = jdbc;
        this.txt = new TransactionTemplate(tm);
    }

    private static Instant ts(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }

    private static Boolean bool(ResultSet rs, String c) throws SQLException { boolean b = rs.getBoolean(c); return rs.wasNull() ? null : b; }

    private static Passkey passkey(ResultSet rs, int i) throws SQLException {
        String[] tr = (String[]) rs.getArray("transports").getArray();
        return new Passkey(rs.getString("tenant_id"), rs.getString("passkey_id"), rs.getString("subject_id"), rs.getString("credential_id"), rs.getString("name"),
                rs.getBytes("attested_credential_data"), rs.getBytes("user_handle"), rs.getLong("sign_count"), rs.getBoolean("uv_initialized"), bool(rs, "backup_eligible"),
                bool(rs, "backup_state"), Arrays.asList(tr), ts(rs, "created_at"), ts(rs, "last_used_at"), ts(rs, "revoked_at"), rs.getLong("version"));
    }

    private static TotpSecret totp(ResultSet rs, int i) throws SQLException {
        return new TotpSecret(rs.getString("tenant_id"), rs.getString("subject_id"), rs.getBytes("secret_ciphertext"), rs.getLong("last_step"));
    }

    @Override
    public Optional<Passkey> passkeyLookup(String credentialId) {
        return txt.execute(s -> {
            jdbc.queryForObject("select set_config('app.native_passkey_credential', ?, true)", String.class, credentialId);
            return jdbc.query("select * from platform.native_passkey where credential_id = ? and revoked_at is null", JdbcNativeCredentialStore::passkey, credentialId).stream().findFirst();
        });
    }

    @Override
    public Optional<TotpSecret> totpLookup(String subjectId) {
        return txt.execute(s -> {
            jdbc.queryForObject("select set_config('app.native_auth_subject', ?, true)", String.class, subjectId);
            return jdbc.query("select * from platform.native_totp where subject_id = ?", JdbcNativeCredentialStore::totp, subjectId).stream().findFirst();
        });
    }

    @Override
    public List<Passkey> activePasskeys(String tenantId, String subjectId) {
        return jdbc.query("select * from platform.native_passkey where tenant_id = ? and subject_id = ? and revoked_at is null order by created_at desc limit 50",
                JdbcNativeCredentialStore::passkey, tenantId, subjectId);
    }

    @Override
    public Optional<Passkey> passkey(String tenantId, String subjectId, String passkeyId) {
        return jdbc.query("select * from platform.native_passkey where tenant_id = ? and subject_id = ? and passkey_id = ?", JdbcNativeCredentialStore::passkey,
                tenantId, subjectId, UUID.fromString(passkeyId)).stream().findFirst();
    }

    @Override
    public void insertPasskey(Passkey p) {
        jdbc.update("insert into platform.native_passkey (tenant_id, passkey_id, subject_id, credential_id, name, attested_credential_data, user_handle, sign_count, uv_initialized, "
                        + "backup_eligible, backup_state, transports, created_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?::text[],?,1)",
                p.tenantId(), UUID.fromString(p.passkeyId()), p.subjectId(), p.credentialId(), p.name(), p.attestedCredentialData(), p.userHandle(), p.signCount(), p.uvInitialized(),
                p.backupEligible(), p.backupState(), "{" + String.join(",", p.transports()) + "}", Timestamp.from(p.createdAt()));
    }

    @Override
    public boolean markPasskeyUsed(String tenantId, String passkeyId, long expectedCount, long newCount, Instant at) {
        return jdbc.update("update platform.native_passkey set sign_count = ?, last_used_at = ? where tenant_id = ? and passkey_id = ? and sign_count = ? and revoked_at is null",
                newCount, Timestamp.from(at), tenantId, UUID.fromString(passkeyId), expectedCount) == 1;
    }

    @Override
    public boolean revokePasskey(String tenantId, String subjectId, String passkeyId, long version, String by, Instant at) {
        return jdbc.update("update platform.native_passkey set revoked_at = ?, revoked_by = ?, version = version + 1 where tenant_id = ? and subject_id = ? and passkey_id = ? "
                + "and version = ? and revoked_at is null", Timestamp.from(at), by, tenantId, subjectId, UUID.fromString(passkeyId), version) == 1;
    }

    @Override
    public Optional<TotpSecret> totp(String tenantId, String subjectId) {
        return jdbc.query("select * from platform.native_totp where tenant_id = ? and subject_id = ?", JdbcNativeCredentialStore::totp, tenantId, subjectId).stream().findFirst();
    }

    @Override
    public boolean insertTotp(TotpSecret t, Instant at) {
        return jdbc.update("insert into platform.native_totp (tenant_id, subject_id, secret_ciphertext, last_step, created_at) values (?,?,?,?,?) on conflict do nothing",
                t.tenantId(), t.subjectId(), t.ciphertext(), t.lastStep(), Timestamp.from(at)) == 1;
    }

    @Override
    public boolean advanceTotp(String tenantId, String subjectId, long step) {
        return jdbc.update("update platform.native_totp set last_step = ? where tenant_id = ? and subject_id = ? and last_step < ?", step, tenantId, subjectId, step) == 1;
    }

    @Override
    public Optional<Failures> failures(String tenantId, String subjectId) {
        return jdbc.query("select failure_count, first_failure_at from platform.native_auth_failure where tenant_id = ? and subject_id = ?",
                (rs, i) -> new Failures(rs.getInt(1), ts(rs, "first_failure_at")), tenantId, subjectId).stream().findFirst();
    }

    @Override
    public Failures recordFailure(String tenantId, String subjectId, Instant at, Instant windowStart) {
        Timestamp now = Timestamp.from(at), ws = Timestamp.from(windowStart);
        return jdbc.queryForObject("insert into platform.native_auth_failure as f (tenant_id, subject_id, failure_count, first_failure_at, last_failure_at) values (?,?,1,?,?) "
                        + "on conflict (tenant_id, subject_id) do update set "
                        + "failure_count = case when f.first_failure_at < ? then 1 else f.failure_count + 1 end, "
                        + "first_failure_at = case when f.first_failure_at < ? then excluded.first_failure_at else f.first_failure_at end, "
                        + "last_failure_at = excluded.last_failure_at returning failure_count, first_failure_at",
                (rs, i) -> new Failures(rs.getInt(1), ts(rs, "first_failure_at")), tenantId, subjectId, now, now, ws, ws);
    }

    @Override
    public void clearFailures(String tenantId, String subjectId) {
        jdbc.update("delete from platform.native_auth_failure where tenant_id = ? and subject_id = ?", tenantId, subjectId);
    }
}
