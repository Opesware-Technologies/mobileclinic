package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.Tariffs.Category;
import com.opeshealth.revenue_cycle.domain.Tariffs.JournalEntry;
import com.opeshealth.revenue_cycle.domain.Tariffs.TariffPrice;
import com.opeshealth.revenue_cycle.domain.Tariffs.TransactionType;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.opeshealth.platform.application.migration.Reconciliation.blank;
import static com.opeshealth.platform.application.migration.Reconciliation.len;
import static com.opeshealth.platform.application.migration.Reconciliation.n;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;
import static com.opeshealth.platform.application.migration.Reconciliation.required;
import static com.opeshealth.platform.application.migration.Reconciliation.validId;

/**
 * Imports the legacy tariff price list ({@code state.tariffPrices}, TariffPriceItem) and accounting journal ({@code state.accountingJournal},
 * AccountingJournalEntry) into the typed tables of D105. Admin only; facilityId required and ABAC-checked (the tables are tenant-wide, the facility scopes the
 * run and its audit row); idempotent (existing ids skipped, never overwritten); dry run writes nothing; reconciled through {@link Reconciliation}.
 *
 * <p>Tariffs: fields are ported as-is, nothing is derived (the subsidized price is NOT recomputed from the co-pay: TypeScript never computed it). A tariff code
 * already used by another tariff is rejected. The modifier becomes {@code legacy-import} (TypeScript kept no modifier).
 *
 * <p>Journal (append-only, insert only): the legacy entry is a single-amount double entry (one debit account, one credit account, one amount), so the debit and
 * credit totals are equal by construction; what can be wrong is checked and rejected, never fixed: the amount must be a positive whole number of XAF, the two
 * accounts must differ, and for an entry the TypeScript engine generated on a price change (description {@code Tariff update for <name> (<old> -> <new> XAF)})
 * the amount is recomputed as |new - old| (the engine's own rule) and a mismatch is rejected. Voucher numbers are kept when they match {@code JRN-YYYY-MM-NNN}
 * and are unique in the tenant; a malformed or duplicate number is rejected (never renumbered); the per-tenant-per-month counter is raised past every imported
 * number so new vouchers cannot collide. The entry date is required (an accounting record is never dated "now").
 */
public class TariffLedgerMigrationService {
    public static final String MODULE = "revenue_cycle";
    public static final String LEGACY_ACTOR = "legacy-import";
    static final Pattern VOUCHER = Pattern.compile("^JRN-(\\d{4})-(0[1-9]|1[0-2])-(\\d{3,9})$");
    /** TypeScript: `Tariff update for ${name} (${old.toLocaleString()} -> ${new.toLocaleString()} XAF)`. Grouping separators vary by locale, so digits only are read. */
    static final Pattern PRICE_CHANGE = Pattern.compile("^Tariff update for .* \\(([0-9][0-9 ,.\\u00A0\\u202F']*) -> ([0-9][0-9 ,.\\u00A0\\u202F']*) XAF\\)$", Pattern.DOTALL);

    public record LegacyTariff(String id, String category, String minsanteTariffCode, String name, Double standardPriceXaf, Double cnpsCoPayPercentage, Double subsidizedPriceXaf,
                               String ledgerAccountCode, String ledgerAccountName, Boolean isTaxExempt, String lastModifiedAt) {}
    public record LegacyJournalEntry(String id, String entryDate, String voucherNumber, String transactionType, String accountDebitCode, String accountDebitName,
                                     String accountCreditCode, String accountCreditName, Double amountXaf, String referenceId, String description, String recordedBy) {}
    public record LegacyExport(List<LegacyTariff> tariffPrices, List<LegacyJournalEntry> accountingJournal) {}

    private final TenantScopedTransactions tx;
    private final TariffRepository repo;
    private final RevenueEvents events;
    private final MigrationRuns runs;
    private final Clock clock;

    public TariffLedgerMigrationService(TenantScopedTransactions tx, TariffRepository repo, RevenueEvents events, MigrationRuns runs, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.runs = runs; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new RevenueException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyTariff> tars = nz(export == null ? null : export.tariffPrices());
        List<LegacyJournalEntry> jnl = nz(export == null ? null : export.accountingJournal());
        try {
            Reconciliation.checkSizes(tars, jnl);
        } catch (IllegalArgumentException e) {
            throw new RevenueException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);

            EntityRun te = new EntityRun("tariffPrices", tars.size());
            Map<String, TariffPrice> accepted = new HashMap<>();
            Set<String> codes = new HashSet<>();
            for (LegacyTariff lt : tars) {
                String id = lt == null ? null : lt.id();
                try {
                    TariffPrice t = toTariff(lt, now);
                    Optional<TariffPrice> existing = accepted.containsKey(t.id()) ? Optional.of(accepted.get(t.id())) : repo.findTariff(ctx.tenantId(), t.id(), false);
                    if (existing.isPresent()) {
                        if (!existing.get().tariffCode().equals(t.tariffCode())) { te.reject(id, "id already exists for another tariff code"); continue; }
                        accepted.putIfAbsent(t.id(), existing.get());
                        te.skip(identity(t), identity(existing.get()));
                        continue;
                    }
                    if (!codes.add(t.tariffCode()) || repo.tariffCodeExists(ctx.tenantId(), t.tariffCode())) { te.reject(id, "tariff code already used: " + t.tariffCode()); continue; }
                    accepted.put(t.id(), t);
                    if (dryRun) { te.imported(line(t), line(t)); continue; }
                    repo.insertTariff(ctx.tenantId(), t);
                    te.imported(line(t), line(repo.findTariff(ctx.tenantId(), t.id(), false).orElseThrow()));
                } catch (RuntimeException e) {
                    te.reject(id, e.getMessage());
                }
            }

            EntityRun je = new EntityRun("accountingJournal", jnl.size());
            Map<String, JournalEntry> acceptedEntries = new HashMap<>();
            Set<String> vouchers = new HashSet<>();
            Map<String, long[]> maxVoucher = new HashMap<>();   // "YYYY|MM" -> {max}
            for (LegacyJournalEntry lj : jnl) {
                String id = lj == null ? null : lj.id();
                try {
                    JournalEntry e = toEntry(lj);
                    Optional<JournalEntry> existing = acceptedEntries.containsKey(e.id()) ? Optional.of(acceptedEntries.get(e.id())) : repo.findEntry(ctx.tenantId(), e.id());
                    if (existing.isPresent()) {
                        if (!existing.get().voucherNumber().equals(e.voucherNumber())) { je.reject(id, "id already exists with another voucher number"); continue; }
                        je.skip(identity(e), identity(existing.get()));
                        continue;
                    }
                    if (!vouchers.add(e.voucherNumber()) || repo.voucherNumberTaken(ctx.tenantId(), e.voucherNumber())) { je.reject(id, "voucher number already used: " + e.voucherNumber()); continue; }
                    acceptedEntries.put(e.id(), e);
                    Matcher m = VOUCHER.matcher(e.voucherNumber());
                    if (m.matches()) {
                        long[] cell = maxVoucher.computeIfAbsent(m.group(1) + "|" + m.group(2), k -> new long[] {0});
                        cell[0] = Math.max(cell[0], Long.parseLong(m.group(3)));
                    }
                    if (dryRun) { je.imported(line(e), line(e)); continue; }
                    repo.insertEntry(ctx.tenantId(), e);
                    je.imported(line(e), line(repo.findEntry(ctx.tenantId(), e.id()).orElseThrow()));
                } catch (RuntimeException ex) {
                    je.reject(id, ex.getMessage());
                }
            }

            if (!dryRun) {
                // Same counter TariffLedgerService.voucher() draws from: name "journal-MM", year YYYY, tenant-wide.
                for (var c : maxVoucher.entrySet()) {
                    String[] k = c.getKey().split("\\|");
                    repo.ensureSequenceAtLeast(ctx.tenantId(), "journal-" + k[1], Integer.parseInt(k[0]), c.getValue()[0] + 1);
                }
            }
            var all = List.of(te.finish(), je.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all), List.of());
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "revenue_cycle.migration.completed",
                        "{\"runId\":\"" + runId + "\",\"tariffPrices\":" + all.get(0).imported() + ",\"journalEntries\":" + all.get(1).imported() + "}");
            }
            return report;
        });
    }

    private static TariffPrice toTariff(LegacyTariff lt, Instant now) {
        if (lt == null) throw new IllegalArgumentException("empty record");
        validId(lt.id());
        required(lt.category(), "category"); required(lt.minsanteTariffCode(), "minsanteTariffCode"); required(lt.name(), "name");
        required(lt.ledgerAccountCode(), "ledgerAccountCode"); required(lt.ledgerAccountName(), "ledgerAccountName");
        len(lt.minsanteTariffCode().trim(), 60, "minsanteTariffCode"); len(lt.name().trim(), 300, "name"); len(lt.ledgerAccountCode(), 20, "ledgerAccountCode"); len(lt.ledgerAccountName(), 200, "ledgerAccountName");
        if (lt.isTaxExempt() == null) throw new IllegalArgumentException("isTaxExempt is required");
        Category cat = enumOf(() -> Category.fromDb(lt.category()), "category", lt.category());
        long coPay = xaf(lt.cnpsCoPayPercentage(), "cnpsCoPayPercentage", false);
        if (coPay > 100) throw new IllegalArgumentException("cnpsCoPayPercentage must be between 0 and 100");
        return new TariffPrice(lt.id(), cat, lt.minsanteTariffCode(), lt.name(), xaf(lt.standardPriceXaf(), "standardPriceXaf", false), (int) coPay,
                xaf(lt.subsidizedPriceXaf(), "subsidizedPriceXaf", false), lt.ledgerAccountCode().trim(), lt.ledgerAccountName(), lt.isTaxExempt(), instant(lt.lastModifiedAt(), "lastModifiedAt", now), LEGACY_ACTOR, 1);
    }

    private static JournalEntry toEntry(LegacyJournalEntry lj) {
        if (lj == null) throw new IllegalArgumentException("empty record");
        validId(lj.id());
        required(lj.entryDate(), "entryDate"); required(lj.voucherNumber(), "voucherNumber"); required(lj.transactionType(), "transactionType");
        required(lj.accountDebitCode(), "accountDebitCode"); required(lj.accountDebitName(), "accountDebitName");
        required(lj.accountCreditCode(), "accountCreditCode"); required(lj.accountCreditName(), "accountCreditName");
        required(lj.referenceId(), "referenceId"); required(lj.description(), "description");
        len(lj.accountDebitCode().trim(), 20, "accountDebitCode"); len(lj.accountCreditCode().trim(), 20, "accountCreditCode");
        len(lj.accountDebitName(), 200, "accountDebitName"); len(lj.accountCreditName(), 200, "accountCreditName");
        len(lj.referenceId(), 200, "referenceId"); len(lj.recordedBy(), 100, "recordedBy");
        if (!VOUCHER.matcher(lj.voucherNumber()).matches()) throw new IllegalArgumentException("voucherNumber is not JRN-YYYY-MM-NNN: " + lj.voucherNumber());
        TransactionType type = enumOf(() -> TransactionType.fromDb(lj.transactionType()), "transactionType", lj.transactionType());
        if (lj.accountDebitCode().trim().equals(lj.accountCreditCode().trim())) throw new IllegalArgumentException("debit and credit accounts are the same (" + lj.accountDebitCode().trim() + "): not a double entry");
        long amount = xaf(lj.amountXaf(), "amountXaf", true);
        Matcher pc = PRICE_CHANGE.matcher(lj.description().trim());
        if (pc.matches()) {
            long before = digits(pc.group(1)), after = digits(pc.group(2));
            long expected = Math.abs(after - before);
            if (expected != amount) throw new IllegalArgumentException("amountXaf " + amount + " does not match the price change in the description (|" + after + " - " + before + "| = " + expected + ")");
        }
        Instant date = instant(lj.entryDate(), "entryDate", null);
        return new JournalEntry(lj.id(), date, lj.voucherNumber(), type, lj.accountDebitCode().trim(), lj.accountDebitName(), lj.accountCreditCode().trim(), lj.accountCreditName(), amount,
                lj.referenceId(), lj.description(), LEGACY_ACTOR + ":" + n(blank(lj.recordedBy())));
    }

    private static long digits(String s) {
        String d = s.replaceAll("[^0-9]", "");
        if (d.isEmpty() || d.length() > 15) throw new IllegalArgumentException("unreadable price in the description");
        return Long.parseLong(d);
    }

    private static <E> E enumOf(java.util.function.Supplier<E> s, String field, String value) {
        try {
            return s.get();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("unknown " + field + ": " + value);
        }
    }

    /** Whole XAF only: a fraction is rejected, never rounded. {@code positive}: zero is rejected too. */
    private static long xaf(Double d, String field, boolean positive) {
        if (d == null) throw new IllegalArgumentException(field + " is required");
        if (d.isNaN() || d.isInfinite() || d != Math.rint(d)) throw new IllegalArgumentException(field + " must be a whole number (no fractions are rounded)");
        if (d < 0) throw new IllegalArgumentException(field + " cannot be negative");
        if (positive && d == 0) throw new IllegalArgumentException(field + " must be positive");
        if (d > 9.0e15) throw new IllegalArgumentException(field + " is too large");
        return d.longValue();
    }

    private static Instant instant(String s, String field, Instant whenMissing) {
        if (s == null || s.isBlank()) {
            if (whenMissing == null) throw new IllegalArgumentException(field + " is required");
            return whenMissing;
        }
        try {
            return s.length() == 10 ? LocalDate.parse(s).atStartOfDay().toInstant(ZoneOffset.UTC) : Instant.parse(s).truncatedTo(ChronoUnit.MICROS);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid " + field);
        }
    }

    // ---- canonical lines ----------------------------------------------------------------------------------------------------
    static String line(TariffPrice t) {
        return String.join("|", "TAR", t.id(), t.category().db(), t.tariffCode(), t.name(), String.valueOf(t.standardPriceXaf()), String.valueOf(t.cnpsCoPayPct()), String.valueOf(t.subsidizedPriceXaf()),
                t.ledgerAccountCode(), t.ledgerAccountName(), String.valueOf(t.taxExempt()), String.valueOf(t.lastModifiedAt().toEpochMilli()), t.lastModifiedByActor());
    }

    /** Skipped tariffs compare identity only: prices legitimately move after the import. */
    static String identity(TariffPrice t) { return String.join("|", "TAR-ID", t.id(), t.tariffCode(), t.category().db()); }

    static String line(JournalEntry e) {
        return String.join("|", "JRN", e.id(), String.valueOf(e.entryDate().toEpochMilli()), e.voucherNumber(), e.type().db(), e.debitCode(), e.debitName(), e.creditCode(), e.creditName(),
                String.valueOf(e.amountXaf()), e.referenceId(), e.description(), e.recordedByActor());
    }

    /** The journal is append-only, so a skipped entry must match in full; any difference shows as a checksum mismatch. */
    static String identity(JournalEntry e) { return line(e); }
}
