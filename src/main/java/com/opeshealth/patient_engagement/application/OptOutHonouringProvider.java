package com.opeshealth.patient_engagement.application;

import com.opeshealth.patient_engagement.domain.Delivery.Outcome;
import com.opeshealth.patient_engagement.domain.Delivery.Permanent;
import com.opeshealth.patient_engagement.domain.Engagement.Channel;

/**
 * Decorator that re-checks the contact opt-out register at SEND time (an opt-out recorded after the dispatch was queued must still stop it; dispatch-time rejection already exists in
 * EngagementService). An opted-out recipient yields a Permanent 'opted_out' outcome, the delegate is never called and nothing is transmitted.
 */
public class OptOutHonouringProvider implements MessageProvider {
    /** Must run in the caller's tenant transaction (the delivery engine's). */
    @FunctionalInterface public interface OptOutLookup { boolean optedOut(String logId, Channel channel); }

    private final MessageProvider delegate;
    private final OptOutLookup lookup;

    public OptOutHonouringProvider(MessageProvider delegate, OptOutLookup lookup) { this.delegate = delegate; this.lookup = lookup; }

    @Override public Channel channel() { return delegate.channel(); }

    @Override
    public Outcome send(Request request) {
        if (lookup.optedOut(request.logId(), request.channel())) return new Permanent("opted_out");
        return delegate.send(request);
    }
}
