package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.articlefeedback.ArticleFeedbackService;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Moderation of public article comments by platform operators (saas_admin, platform_admin; role checked first, 403 for everyone else). Product
 * "platform" (no API key reaches it). Approve publishes a PENDING (or previously rejected) comment; reject keeps it off the page (also takes an approved
 * one down). Every decision is audited (APPROVE_ARTICLE_COMMENT / REJECT_ARTICLE_COMMENT). The reader's e-mail is never returned, here either.
 */
@RestController
@RequestMapping("/api/v1/platform/article-feedback")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PlatformArticleFeedbackController {
    public record ModerationView(String id, String slug, String name, String body, String status, String createdAt, String decidedBy, String decidedAt, long version) {}
    public record ModerationPageView(List<ModerationView> items, String nextCursor) {}

    private final ArticleFeedbackService service;

    public PlatformArticleFeedbackController(ArticleFeedbackService service) { this.service = service; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        service.requireModerator(ctx);
        return ctx;
    }

    static ModerationView view(ArticleFeedbackService.ModerationItem i) {
        return new ModerationView(i.id(), i.slug(), i.name(), i.body(), i.status(), i.createdAt().toString(), i.decidedBy(), i.decidedAt() == null ? null : i.decidedAt().toString(), i.version());
    }

    @GetMapping("/comments")
    public ModerationPageView comments(@RequestParam(required = false) String status, @RequestParam(required = false) String slug,
                                       @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.list(gate(), status, slug, cursor, limit);
        return new ModerationPageView(p.items().stream().map(PlatformArticleFeedbackController::view).toList(), p.nextCursor());
    }

    @PostMapping("/comments/{id}/approve")
    public ModerationView approve(@PathVariable String id) { return view(service.approve(gate(), id)); }

    @PostMapping("/comments/{id}/reject")
    public ModerationView reject(@PathVariable String id) { return view(service.reject(gate(), id)); }
}
