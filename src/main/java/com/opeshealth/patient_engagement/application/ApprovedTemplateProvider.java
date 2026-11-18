package com.opeshealth.patient_engagement.application;

import com.opeshealth.patient_engagement.domain.Delivery.Outcome;
import com.opeshealth.patient_engagement.domain.Delivery.Permanent;
import com.opeshealth.patient_engagement.domain.Engagement.Channel;
import java.util.Set;

/**
 * Decorator in front of every EXTERNAL messaging adapter (SMS gateway, WhatsApp): a message body leaves the system only when its template code is on the clinic-approved list
 * ({@code opes.messaging.approved-templates}, default EMPTY = nothing is transmitted). Template text can carry patient information; only a template the clinic has reviewed for what it
 * discloses on a third-party channel may be sent. Anything else (no template code, an unapproved code) is a Permanent 'template_not_approved' outcome and the delegate is never called.
 */
public class ApprovedTemplateProvider implements MessageProvider {
    private final MessageProvider delegate;
    private final Set<String> approved;

    public ApprovedTemplateProvider(MessageProvider delegate, Set<String> approvedTemplateCodes) { this.delegate = delegate; this.approved = Set.copyOf(approvedTemplateCodes); }

    @Override public Channel channel() { return delegate.channel(); }

    @Override
    public Outcome send(Request request) {
        if (request.templateCode() == null || !approved.contains(request.templateCode())) return new Permanent("template_not_approved");
        return delegate.send(request);
    }
}
