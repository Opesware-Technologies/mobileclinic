package com.opeshealth.governance.application;

import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.domain.CodeSystemCsv;
import com.opeshealth.governance.domain.Governance.*;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Generic code-system importer (module 90, D444-D446): turns an owner-supplied delimited file (ICD-10, LOINC, ATC, ...) into {@code governance.terminology_concept} rows.
 * Nothing is bundled and nothing is guessed: the caller names the code system, the domain, the MINSANTE category and which header column holds which field; the French
 * display must come from a column, or the caller must explicitly accept English as the French display. Rows already present (system + code) are skipped, so a repeat of the
 * same file changes nothing. Invalid rows are reported by row number, never silently dropped. {@code dryRun} validates and counts without writing.
 */
public class TerminologyImportService {
    /** Placeholder cap (opes.terminology.import.max-rows, CLINICAL_REVIEW_TODO). */
    public static final int DEFAULT_MAX_ROWS = 100_000;
    private static final int MAX_REJECTS_REPORTED = 100;

    public record Request(CodeSystem system, Domain domain, String minsanteCategory, String codeColumn, String displayEnColumn, String displayFrColumn, boolean displayFrFallsBackToEn, char delimiter, String csv, boolean dryRun) {}
    public record Reject(int row, String reason) {}
    public record Result(boolean dryRun, int rowsRead, int created, int skippedExisting, int rejected, List<Reject> rejects, boolean rejectsTruncated) {}

    private final TenantScopedTransactions tx;
    private final GovernanceRepository repo;
    private final GovernanceEvents events;
    private final Clock clock;
    private final int maxRows;

    public TerminologyImportService(TenantScopedTransactions tx, GovernanceRepository repo, GovernanceEvents events, Clock clock, int maxRows) {
        this.tx = tx; this.repo = repo; this.events = events; this.clock = clock; this.maxRows = maxRows;
    }

    /** Role gate, callable before the body is interpreted. */
    public void authorize(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(GovernanceService.WRITE_ROLES::contains)) throw new GovernanceException(Kind.FORBIDDEN, "role not permitted");
    }

    public Result importCsv(TenantContext ctx, Request in) {
        authorize(ctx);
        if (in.system() == null || in.domain() == null) throw new GovernanceException(Kind.INVALID, "codeSystem and domain are required");
        if (blank(in.minsanteCategory())) throw new GovernanceException(Kind.INVALID, "minsanteCategory is required");
        if (blank(in.codeColumn()) || blank(in.displayEnColumn())) throw new GovernanceException(Kind.INVALID, "codeColumn and displayEnColumn are required");
        if (blank(in.displayFrColumn()) && !in.displayFrFallsBackToEn()) throw new GovernanceException(Kind.INVALID, "name displayFrColumn or set displayFrFallsBackToEn");
        List<List<String>> rows;
        try {
            rows = CodeSystemCsv.parse(in.csv(), in.delimiter(), maxRows);
        } catch (GovernanceValidationException e) {
            throw new GovernanceException(Kind.INVALID, e.getMessage());
        }
        if (rows.isEmpty()) throw new GovernanceException(Kind.INVALID, "the file is empty");
        List<String> header = rows.get(0).stream().map(h -> h.trim().toLowerCase(Locale.ROOT)).toList();
        int iCode = col(header, in.codeColumn()), iEn = col(header, in.displayEnColumn()), iFr = blank(in.displayFrColumn()) ? -1 : col(header, in.displayFrColumn());

        return tx.execute(ctx, () -> {
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Set<String> seen = new HashSet<>();
            List<Reject> rejects = new ArrayList<>();
            int created = 0, skipped = 0, rejected = 0;
            for (int r = 1; r < rows.size(); r++) {
                List<String> f = rows.get(r);
                int rowNo = r + 1;   // spreadsheet-style: the header is row 1
                String code = cell(f, iCode), en = cell(f, iEn), fr = iFr < 0 ? en : cell(f, iFr);
                if (iFr >= 0 && fr.isEmpty() && in.displayFrFallsBackToEn()) fr = en;
                String problem = null;
                if (code.isEmpty()) problem = "code is empty";
                else if (code.length() > 80) problem = "code is longer than 80 characters";
                else if (en.isEmpty()) problem = "English display is empty";
                else if (fr.isEmpty()) problem = "French display is empty";
                else if (en.length() > 400 || fr.length() > 400) problem = "display is longer than 400 characters";
                else if (!seen.add(code)) problem = "duplicate code in the file";
                if (problem != null) {
                    rejected++;
                    if (rejects.size() < MAX_REJECTS_REPORTED) rejects.add(new Reject(rowNo, problem));
                    continue;
                }
                if (repo.conceptExists(ctx.tenantId(), in.system(), code)) { skipped++; continue; }
                created++;
                if (!in.dryRun()) repo.insertConcept(ctx.tenantId(), new Concept(UUID.randomUUID().toString(), in.domain(), code, in.system(), en, fr, in.minsanteCategory().trim(), true, List.of(), ctx.actorId(), now, 1));
            }
            if (!in.dryRun() && created > 0) events.publish(ctx, null, in.system().db(), "terminology_import", "governance.terminology.imported",
                    "{\"system\":\"" + in.system().db() + "\",\"created\":" + created + ",\"skippedExisting\":" + skipped + ",\"rejected\":" + rejected + "}");
            return new Result(in.dryRun(), rows.size() - 1, created, skipped, rejected, rejects, rejected > rejects.size());
        });
    }

    private static int col(List<String> header, String name) {
        int i = header.indexOf(name.trim().toLowerCase(Locale.ROOT));
        if (i < 0) throw new GovernanceException(Kind.INVALID, "column not found in the header: " + name.trim());
        return i;
    }

    private static String cell(List<String> f, int i) { return i < f.size() ? f.get(i).trim() : ""; }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
