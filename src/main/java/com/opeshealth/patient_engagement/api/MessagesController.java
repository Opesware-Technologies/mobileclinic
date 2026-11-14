package com.opeshealth.patient_engagement.api;

import com.opeshealth.patient_engagement.api.EngagementDtos.*;
import com.opeshealth.patient_engagement.application.EngagementService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/patient-engagement/messages")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MessagesController extends EngagementApi {
    private final EngagementService service;

    public MessagesController(EngagementService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    /** Newest first. The default channel is 'general' (as in TypeScript). */
    @GetMapping
    public MessagePage list(@RequestParam(required = false) String channelId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.messages(gate(), channelId, cursor, bounded(limit));
        return new MessagePage(page.items().stream().map(EngagementDtos::view).toList(), page.nextCursor());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MessageView send(@RequestBody MessageRequest in) {
        var ctx = gate();
        return EngagementDtos.view(service.sendMessage(ctx, in.facilityId(), in.channelId(), in.text(), in.senderName()));
    }
}
