package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Module 55 minimal general ledger. The chart of accounts is clinic-entered (nothing seeded, no codes invented). A journal entry is proposed by a maker (draft) and
 * posted by a different checker (platform.approval_guard); posted entries are append-only. Period close is an owner decision and is deliberately not built.
 * Roles are placeholders (D105): no finance role exists yet, so write = admin, read = admin|saas_admin.
 */
public class GeneralLedgerService {
    public static final Set<String> READ_ROLES = Set.of("admin", "saas_admin", "accountant");
    public static final Set<String> WRITE_ROLES = Set.of("admin");
    public static final Set<String> TYPES = Set.of("asset", "liability", "equity", "revenue", "expense");

    public record Account(String id, String code, String name, String accountType, String createdBy, Instant createdAt) {}
    public record Line(String accountCode, String side, long amount) {}
    public record Entry(String id, LocalDate entryDate, String description, List<Line> lines, String status, String maker, Instant madeAt, String checker, Instant decidedAt, String decisionNote) {
        public String etag() { return "\"" + id + ":" + status + "\""; }
    }
    public record Page<T>(List<T> items, String nextCursor) {}

    public interface Repository {
        java.util.Optional<Account> findAccount(String tenant, String id);
        boolean accountCodeExists(String tenant, String code);
        void insertAccount(String tenant, Account a);
        Page<Account> accounts(String tenant, String cursor, int limit);
        Set<String> existingCodes(String tenant, Set<String> codes);
        void insertEntry(String tenant, Entry e);
        java.util.Optional<Entry> findEntry(String tenant, String id, boolean lock);
        void decide(String tenant, String id, String status, String checker, Instant at, String note);
        Page<Entry> entries(String tenant, String status, String cursor, int limit);
    }

    private final TenantScopedTransactions tx;
    private final Repository repo;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public GeneralLedgerService(TenantScopedTransactions tx, Repository repo, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.idempotency = idempotency; this.clock = clock;
    }

    public GeneralLedgerService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a, "audit"); return this; }

    public Account createAccount(TenantContext ctx, String code, String name, String type, String key) {
        requireRole(ctx, WRITE_ROLES);
        if (code == null || code.isBlank() || name == null || name.isBlank()) throw new RevenueException(Kind.INVALID, "code and name are required");
        if (type == null || !TYPES.contains(type)) throw new RevenueException(Kind.INVALID, "invalid accountType");
        return tx.execute(ctx, () -> {
            String material = material("gl-account", code, name, type);
            var prior = replay(ctx, key, material);
            if (prior != null) return repo.findAccount(ctx.tenantId(), prior.resultId()).orElseThrow();
            if (repo.accountCodeExists(ctx.tenantId(), code.trim())) throw new RevenueException(Kind.INVALID, "account code already exists");
            Account a = new Account(UUID.randomUUID().toString(), code.trim(), name.trim(), type, ctx.actorId(), now());
            repo.insertAccount(ctx.tenantId(), a);
            audit.record(ctx, null, "UPDATE_TARIFF", a.id(), "Added ledger account " + a.code());
            remember(ctx, key, material, a.id());
            return a;
        });
    }

    public Page<Account> accounts(TenantContext ctx, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.accounts(ctx.tenantId(), cursor, bounded(limit)));
    }

    /** Validates (at least two lines, positive whole amounts, known accounts, debits = credits) and records a DRAFT; nothing is posted until another user approves. */
    public Entry propose(TenantContext ctx, LocalDate date, String description, List<Line> lines, String key) {
        requireRole(ctx, WRITE_ROLES);
        if (date == null) throw new RevenueException(Kind.INVALID, "entryDate is required");
        if (description == null || description.isBlank()) throw new RevenueException(Kind.INVALID, "description is required");
        if (lines == null || lines.size() < 2) throw new RevenueException(Kind.INVALID, "an entry needs at least two lines");
        long debit = 0, credit = 0;
        Set<String> codes = new HashSet<>();
        for (Line l : lines) {
            if (l == null || l.accountCode() == null || l.accountCode().isBlank()) throw new RevenueException(Kind.INVALID, "accountCode is required on every line");
            if (l.amount() <= 0) throw new RevenueException(Kind.INVALID, "line amounts must be positive");
            if ("debit".equals(l.side())) debit = Math.addExact(debit, l.amount());
            else if ("credit".equals(l.side())) credit = Math.addExact(credit, l.amount());
            else throw new RevenueException(Kind.INVALID, "side must be debit or credit");
            codes.add(l.accountCode());
        }
        if (debit != credit) throw new RevenueException(Kind.INVALID, "journal entry must balance: debits equal credits");
        return tx.execute(ctx, () -> {
            String material = material("gl-entry", String.valueOf(date), description, String.valueOf(lines));
            var prior = replay(ctx, key, material);
            if (prior != null) return repo.findEntry(ctx.tenantId(), prior.resultId(), false).orElseThrow();
            if (!repo.existingCodes(ctx.tenantId(), codes).containsAll(codes)) throw new RevenueException(Kind.INVALID, "unknown account code on a line (the clinic must enter its chart of accounts first)");
            Entry e = new Entry(UUID.randomUUID().toString(), date, description.trim(), new ArrayList<>(lines), "draft", ctx.actorId(), now(), null, null, null);
            repo.insertEntry(ctx.tenantId(), e);
            audit.record(ctx, null, "UPDATE_TARIFF", e.id(), "Proposed ledger journal entry (draft, needs a second admin)");
            remember(ctx, key, material, e.id());
            return e;
        });
    }

    public Entry approve(TenantContext ctx, String id, String ifMatch, String note) { return decide(ctx, id, ifMatch, "approved", note); }

    public Entry reject(TenantContext ctx, String id, String ifMatch, String note) {
        if (note == null || note.isBlank()) throw new RevenueException(Kind.INVALID, "a rejection needs a reason");
        return decide(ctx, id, ifMatch, "rejected", note);
    }

    private Entry decide(TenantContext ctx, String id, String ifMatch, String status, String note) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            Entry e = repo.findEntry(ctx.tenantId(), id, true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "journal entry not found"));
            if (ifMatch == null || !ifMatch.equals(e.etag())) throw new RevenueException(Kind.VERSION_CONFLICT, "journal entry changed or If-Match is stale");
            if (!"draft".equals(e.status())) throw new RevenueException(Kind.VERSION_CONFLICT, "a decided entry is final");
            if (ctx.actorId().equals(e.maker())) throw new RevenueException(Kind.SEPARATION_OF_DUTIES, "the person who proposed an entry cannot decide it");
            repo.decide(ctx.tenantId(), id, status, ctx.actorId(), now(), note);
            audit.record(ctx, null, "UPDATE_TARIFF", id, ("approved".equals(status) ? "Posted" : "Rejected") + " ledger journal entry");
            return repo.findEntry(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public Entry get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.findEntry(ctx.tenantId(), id, false).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "journal entry not found")));
    }

    public Page<Entry> entries(TenantContext ctx, String status, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.entries(ctx.tenantId(), status, cursor, bounded(limit)));
    }

    /** Length-prefixed so field boundaries cannot be shifted between distinct requests. */
    static String material(String... parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) b.append(p == null ? -1 : p.length()).append(':').append(p == null ? "" : p).append(';');
        return b.toString();
    }

    private IdempotencyKeys.Prior replay(TenantContext ctx, String key, String material) {
        if (key == null || idempotency == null) return null;
        var prior = idempotency.find(ctx.tenantId(), key);
        if (prior.isEmpty()) return null;
        if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new RevenueException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return prior.get();
    }

    private void remember(TenantContext ctx, String key, String material, String resultId) {
        if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), resultId);
    }

    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
    }
}
