package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.mail.EmailLogRepository.Entry;
import com.opeshealth.platform.application.mail.EmailLogService;
import com.opeshealth.platform.application.mail.EmailLogService.EmailLogException;
import com.opeshealth.platform.domain.TenantContext;
import java.net.URI;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Every e-mail the application sent (platform.email_log, V60820), for platform operators (saas_admin, platform_admin; role checked first, 403 for everyone
 * else). Product "platform" (no API key reaches it). Read only; the list carries no bodies; the detail carries the exact HTML and text that were sent (render
 * the HTML only in a sandboxed iframe). No store: responses are never cached.
 */
@RestController
@RequestMapping("/api/v1/platform/email-log")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PlatformEmailLogController {
    public record EmailLogItem(String id, String createdAt, String kind, String recipient, String cc, String bcc, String replyTo, String subject, String language,
                               String relatedRef, String status, int attempts, String lastError, String sentAt) {}
    public record EmailLogDetail(String id, String createdAt, String kind, String recipient, String cc, String bcc, String replyTo, String subject, String language,
                                 String relatedRef, String status, int attempts, String lastError, String sentAt, String htmlBody, String textBody) {}
    public record EmailLogPage(List<EmailLogItem> items, String nextCursor) {}

    private final EmailLogService service;

    public PlatformEmailLogController(EmailLogService service) { this.service = service; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        service.requireOperator(ctx);
        return ctx;
    }

    private static String s(java.time.Instant i) { return i == null ? null : i.toString(); }

    static EmailLogItem item(Entry e) {
        return new EmailLogItem(e.id(), s(e.createdAt()), e.kind(), e.recipient(), e.cc(), e.bcc(), e.replyTo(), e.subject(), e.language(), e.relatedRef(), e.status(),
                e.attempts(), e.lastError(), s(e.sentAt()));
    }

    @GetMapping
    public ResponseEntity<EmailLogPage> list(@RequestParam(required = false) String kind, @RequestParam(required = false) String status,
                                             @RequestParam(required = false) String q, @RequestParam(required = false) String cursor,
                                             @RequestParam(defaultValue = "50") int limit) {
        var p = service.list(gate(), kind, status, q, cursor, limit);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new EmailLogPage(p.items().stream().map(PlatformEmailLogController::item).toList(), p.nextCursor()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<EmailLogDetail> get(@PathVariable String id) {
        Entry e = service.get(gate(), id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new EmailLogDetail(e.id(), s(e.createdAt()), e.kind(), e.recipient(), e.cc(), e.bcc(),
                e.replyTo(), e.subject(), e.language(), e.relatedRef(), e.status(), e.attempts(), e.lastError(), s(e.sentAt()), e.htmlBody(), e.textBody()));
    }

    @ExceptionHandler(EmailLogException.class)
    ProblemDetail handle(EmailLogException e) {
        HttpStatus st = switch (e.kind()) {
            case INVALID -> HttpStatus.BAD_REQUEST;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
        };
        ProblemDetail p = ProblemDetail.forStatusAndDetail(st, e.getMessage());
        p.setType(URI.create("https://opeshealth.example/problems/" + e.kind().name().toLowerCase().replace('_', '-')));
        p.setTitle(e.kind().name());
        return p;
    }
}
