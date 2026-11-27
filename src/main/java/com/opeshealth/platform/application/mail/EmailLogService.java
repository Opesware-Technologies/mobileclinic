package com.opeshealth.platform.application.mail;

import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.mail.EmailLogRepository.Entry;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The SaaS operators' e-mail log (saas_admin, platform_admin; role checked first, 403 for everyone else). Read only: the list carries no bodies, the
 * detail carries the exact HTML and text that were sent (the SPA renders the HTML in a sandboxed iframe). Not audited, like the website-inquiry list.
 */
public class EmailLogService {
    public static final Set<String> OPERATOR_ROLES = Set.of("saas_admin", "platform_admin");
    public static final Set<String> KINDS = Set.of("inquiry_notice", "inquiry_ack", "welcome_tenant_admin", "welcome_staff");
    public static final Set<String> STATUSES = Set.of("QUEUED", "SENT", "FAILED", "SKIPPED");
    private static final Pattern ID = Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");

    public static class EmailLogException extends RuntimeException {
        public enum Kind { INVALID, FORBIDDEN, NOT_FOUND }
        private final Kind kind;
        public EmailLogException(Kind kind, String message) { super(message); this.kind = kind; }
        public Kind kind() { return kind; }
    }

    public record Page(List<Entry> items, String nextCursor) {}

    private final EmailLogRepository repo;
    private final TenantScopedTransactions tx;

    public EmailLogService(EmailLogRepository repo, TenantScopedTransactions tx) {
        this.repo = Objects.requireNonNull(repo);
        this.tx = Objects.requireNonNull(tx);
    }

    public void requireOperator(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(OPERATOR_ROLES::contains)) throw new EmailLogException(EmailLogException.Kind.FORBIDDEN, "role not permitted");
    }

    public Page list(TenantContext ctx, String kind, String status, String q, String cursor, int limit) {
        requireOperator(ctx);
        String k = kind == null || kind.isBlank() ? null : kind.strip();
        if (k != null && !KINDS.contains(k)) throw new EmailLogException(EmailLogException.Kind.INVALID, "unknown kind");
        String st = status == null || status.isBlank() ? null : status.strip().toUpperCase(Locale.ROOT);
        if (st != null && !STATUSES.contains(st)) throw new EmailLogException(EmailLogException.Kind.INVALID, "status must be QUEUED, SENT, FAILED or SKIPPED");
        String query = q == null || q.isBlank() ? null : q.strip();
        if (query != null && query.length() > 120) throw new EmailLogException(EmailLogException.Kind.INVALID, "q must be at most 120 characters");
        int offset = 0;
        if (cursor != null && !cursor.isBlank()) {
            try { offset = Integer.parseInt(cursor); } catch (NumberFormatException e) { throw new EmailLogException(EmailLogException.Kind.INVALID, "invalid cursor"); }
            if (offset < 0 || offset > 100_000) throw new EmailLogException(EmailLogException.Kind.INVALID, "invalid cursor");
        }
        int n = Math.max(1, Math.min(limit, 200));
        final int from = offset;
        List<Entry> rows = tx.execute(ctx, () -> { repo.bindPlatformActor(ctx.actorId()); return repo.list(k, st, query, from, n + 1); });
        return new Page(rows.stream().limit(n).toList(), rows.size() > n ? Integer.toString(from + n) : null);
    }

    public Entry get(TenantContext ctx, String id) {
        requireOperator(ctx);
        if (id == null || !ID.matcher(id).matches()) throw new EmailLogException(EmailLogException.Kind.NOT_FOUND, "e-mail not found");
        return tx.execute(ctx, () -> {
            repo.bindPlatformActor(ctx.actorId());
            return repo.find(id).orElseThrow(() -> new EmailLogException(EmailLogException.Kind.NOT_FOUND, "e-mail not found"));
        });
    }
}
