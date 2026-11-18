package com.opeshealth.research_ctms.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.research_ctms.application.CategoryExportRepository.JobRow;
import com.opeshealth.research_ctms.application.CategoryExportService;
import com.opeshealth.research_ctms.application.ExportEngineException;
import com.opeshealth.research_ctms.application.ExportEngineException.Kind;
import com.opeshealth.research_ctms.domain.CategoryExports.PrivacyConfig;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Asynchronous category export jobs (flag {@code api.export_jobs}, default OFF): submit (202), poll, cancel, a short-lived signed download reference and the download itself, plus the clinic privacy configuration
 * without which every export is refused. The flag is checked first, then the role, and only then any body or parameter.
 */
@RestController
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class CategoryExportJobsController {
    static final String FLAG = "api.export_jobs";

    public record SubmitRequest(String exportCategory, String domain, String format, String irbProtocol, String intendedUse, List<String> facilityIds) {}

    public record PrivacyConfigRequest(Integer kThreshold, Integer smallCellThreshold, Integer maxRows) {}

    public record PrivacyConfigView(int kThreshold, int smallCellThreshold, Integer maxRows, long version) {}

    public record JobView(String id, String status, String exportCategory, String domain, String format, String irbProtocol, String intendedUse, List<String> facilityIds, int kThreshold, int smallCellThreshold, int maxRows,
                          long maxBytes, String requestedBy, Instant requestedAt, Instant startedAt, Instant finishedAt, Instant expiresAt, String cancelledBy, String errorCode, String errorMessage, Integer studySaltKeyVersion,
                          Long recordCount, Long sourceRecordCount, Long removedByKAnonymity, String filename, String mimeType, String checksumSha256, Long byteSize, Object privacyReport, long version) {}

    public record JobPage(List<JobView> items, String nextCursor) {}

    public record DownloadLinkView(String ref, Instant expiresAt, String href) {}

    private final CategoryExportService service;
    private final TenantFeatureFlags flags;

    public CategoryExportJobsController(CategoryExportService service, TenantFeatureFlags flags) {
        this.service = service;
        this.flags = flags;
    }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new ExportEngineException(Kind.NOT_FOUND, "NOT_FOUND", "module API not enabled for this tenant");
        return ctx;
    }

    private TenantContext secured() {
        TenantContext ctx = gate();
        CategoryExportService.requireRole(ctx);
        return ctx;
    }

    static JobView view(JobRow j) {
        return new JobView(j.id(), j.status().db(), j.category(), j.domain(), j.format(), j.irbProtocol(), j.intendedUse(), j.facilityIds(), j.kThreshold(), j.smallCellThreshold(), j.maxRows(), j.maxBytes(), j.requestedBy(),
                j.requestedAt(), j.startedAt(), j.finishedAt(), j.expiresAt(), j.cancelledBy(), j.errorCode(), j.errorMessage(), j.saltKeyVersion(), j.recordCount(), j.sourceRecordCount(), j.removedByKAnonymity(), j.filename(),
                j.mimeType(), j.checksumSha256(), j.byteSize(), CategoryExportService.privacyReport(j), j.version());
    }

    private static String requireKey(String key) {
        if (key == null || key.isBlank()) throw new ExportEngineException(Kind.INVALID, "INVALID", "Idempotency-Key header is required");
        return key;
    }

    @PostMapping("/api/v1/research-ctms/export-jobs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public JobView submit(@RequestBody(required = false) SubmitRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = secured();
        requireKey(key);
        if (in == null) throw new ExportEngineException(Kind.INVALID, "INVALID", "request body is required");
        var req = CategoryExportService.request(in.exportCategory(), in.domain(), in.format(), in.irbProtocol(), in.intendedUse(), in.facilityIds() == null ? null : new LinkedHashSet<>(in.facilityIds()));
        return view(service.submit(ctx, req, key));
    }

    @GetMapping("/api/v1/research-ctms/export-jobs")
    public JobPage list(@RequestParam(required = false) String cursor, @RequestParam(required = false) String limit) {
        var ctx = secured();
        int n = 50;
        if (limit != null) {
            try { n = Integer.parseInt(limit); } catch (NumberFormatException e) { throw new ExportEngineException(Kind.INVALID, "INVALID", "invalid limit"); }
        }
        var page = service.list(ctx, cursor, n);
        return new JobPage(page.items().stream().map(CategoryExportJobsController::view).toList(), page.nextCursor());
    }

    @GetMapping("/api/v1/research-ctms/export-jobs/{id}")
    public JobView get(@PathVariable String id) {
        var ctx = secured();
        return view(service.get(ctx, id));
    }

    @PostMapping("/api/v1/research-ctms/export-jobs/{id}/cancellation")
    public JobView cancel(@PathVariable String id) {
        var ctx = secured();
        return view(service.cancel(ctx, id));
    }

    @PostMapping("/api/v1/research-ctms/export-jobs/{id}/download-links")
    @ResponseStatus(HttpStatus.CREATED)
    public DownloadLinkView downloadLink(@PathVariable String id) {
        var ctx = secured();
        var link = service.issueDownload(ctx, id);
        return new DownloadLinkView(link.ref(), link.expiresAt(), "/api/v1/research-ctms/export-jobs/" + id + "/download?ref=" + link.ref());
    }

    @GetMapping("/api/v1/research-ctms/export-jobs/{id}/download")
    public ResponseEntity<String> download(@PathVariable String id, @RequestParam(required = false) String ref) {
        var ctx = secured();
        var d = service.download(ctx, id, ref);
        String safeName = d.filename().replaceAll("[^A-Za-z0-9._-]", "-");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + safeName + "\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(d.mimeType()))
                .body(d.payload());
    }

    @GetMapping("/api/v1/research-ctms/export-jobs/privacy-config")
    public ResponseEntity<PrivacyConfigView> privacyConfig() {
        var ctx = secured();
        PrivacyConfig c = service.privacyConfig(ctx).orElseThrow(() -> new ExportEngineException(Kind.NOT_FOUND, "PRIVACY_CONFIG_UNSET", "the export privacy configuration has not been set"));
        return ResponseEntity.ok().eTag("\"" + c.version() + "\"").body(new PrivacyConfigView(c.kThreshold(), c.smallCellThreshold(), c.maxRows(), c.version()));
    }

    @PutMapping("/api/v1/research-ctms/export-jobs/privacy-config")
    public ResponseEntity<PrivacyConfigView> savePrivacyConfig(@RequestBody(required = false) PrivacyConfigRequest in, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = gate();
        CategoryExportService.requireConfigRole(ctx);
        if (in == null) throw new ExportEngineException(Kind.INVALID, "INVALID", "request body is required");
        Long expected = null;
        if (ifMatch != null && !ifMatch.isBlank()) {
            try { expected = Long.parseLong(ifMatch.replace("W/", "").replace("\"", "").trim()); } catch (NumberFormatException e) { throw new ExportEngineException(Kind.PRECONDITION_FAILED, "VERSION_MISMATCH", "invalid If-Match"); }
        }
        PrivacyConfig c = service.savePrivacyConfig(ctx, in.kThreshold(), in.smallCellThreshold(), in.maxRows(), expected);
        return ResponseEntity.ok().eTag("\"" + c.version() + "\"").body(new PrivacyConfigView(c.kThreshold(), c.smallCellThreshold(), c.maxRows(), c.version()));
    }
}
