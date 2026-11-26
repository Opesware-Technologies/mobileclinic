package com.opeshealth.platform.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.websiteintake.WebsiteInquiryRepository.Inquiry;
import com.opeshealth.platform.application.websiteintake.WebsiteIntakeService;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public website submissions for platform operators (saas_admin, platform_admin; role checked first, 403 for everyone else). Product "platform" (no API key
 * reaches it). NEW until an operator marks it handled (audited HANDLE_WEBSITE_INQUIRY); never deleted. notifyStatus shows whether the sales-inbox e-mail
 * went out (SENT / FAILED / SKIPPED / PENDING).
 */
@RestController
@RequestMapping("/api/v1/platform/website-inquiries")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PlatformWebsiteInquiriesController {
    public record InquiryView(String id, String referenceCode, String kind, String fullName, String email, String organization, String facilityType, String message,
                              Map<String, Object> details, String status, String createdAt, String handledBy, String handledAt, String notifyStatus, int notifyAttempts,
                              long version) {}
    public record InquiryPageView(List<InquiryView> items, String nextCursor) {}

    private final WebsiteIntakeService service;

    public PlatformWebsiteInquiriesController(WebsiteIntakeService service) { this.service = service; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        service.requireOperator(ctx);
        return ctx;
    }

    static InquiryView view(Inquiry i) {
        return new InquiryView(i.id(), i.referenceCode(), i.kind(), i.fullName(), i.email(), i.organization(), i.facilityType(), i.message(), i.details(), i.status(),
                i.createdAt().toString(), i.handledBy(), i.handledAt() == null ? null : i.handledAt().toString(), i.notifyStatus(), i.notifyAttempts(), i.version());
    }

    @GetMapping
    public InquiryPageView list(@RequestParam(required = false) String status, @RequestParam(required = false) String kind,
                                @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.list(gate(), status, kind, cursor, limit);
        return new InquiryPageView(p.items().stream().map(PlatformWebsiteInquiriesController::view).toList(), p.nextCursor());
    }

    @PostMapping("/{id}/handled")
    public InquiryView handled(@PathVariable String id) { return view(service.markHandled(gate(), id)); }
}
