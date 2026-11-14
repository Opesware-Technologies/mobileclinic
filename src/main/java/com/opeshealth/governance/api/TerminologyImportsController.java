package com.opeshealth.governance.api;

import com.opeshealth.governance.api.GovernanceDtos.*;
import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.application.TerminologyImportService;
import com.opeshealth.governance.domain.Governance.*;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/** Admin-only generic importer for owner-supplied code-system files (module 90, D444). Repeating the same file is safe: existing codes are skipped. */
@RestController
@RequestMapping("/api/v1/governance/terminology-imports")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class TerminologyImportsController extends GovernanceApi {
    private final TerminologyImportService service;

    public TerminologyImportsController(TerminologyImportService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    @PostMapping
    public TerminologyImportResult importFile(@RequestBody TerminologyImportRequest in) {
        var ctx = gate();
        service.authorize(ctx);   // role BEFORE the body is interpreted
        char delimiter = in.delimiter() == null || in.delimiter().isEmpty() ? ',' : in.delimiter().equals("\\t") ? '\t' : in.delimiter().charAt(0);
        if (in.delimiter() != null && in.delimiter().length() > 1 && !in.delimiter().equals("\\t")) throw new GovernanceException(Kind.INVALID, "invalid delimiter");
        var r = service.importCsv(ctx, new TerminologyImportService.Request(parse(in.codeSystem(), CodeSystem::fromDb, "codeSystem"), parse(in.domain(), Domain::fromDb, "domain"), in.minsanteCategory(), in.codeColumn(), in.displayEnColumn(),
                in.displayFrColumn(), Boolean.TRUE.equals(in.displayFrFallsBackToEn()), delimiter, in.csv(), Boolean.TRUE.equals(in.dryRun())));
        return new TerminologyImportResult(r.dryRun(), r.rowsRead(), r.created(), r.skippedExisting(), r.rejected(), r.rejects().stream().map(x -> new TerminologyImportReject(x.row(), x.reason())).toList(), r.rejectsTruncated());
    }
}
