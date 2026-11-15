package com.opeshealth.patient_engagement.application;

import com.opeshealth.patient_engagement.domain.Delivery.Outcome;
import com.opeshealth.patient_engagement.domain.Engagement.Channel;

/**
 * Port for a messaging provider (SMS, WhatsApp, e-mail, push, voice). NO implementation ships: the owner supplies one per channel (D441). With no adapter for a
 * channel the delivery engine leaves the dispatch 'queued' and touches nothing (fail closed). An adapter must bound its own network time and return, never block.
 */
public interface NotificationProvider {
    record Request(String logId, Channel channel, String phone, String message, String templateCode) {}

    Channel channel();

    /** Attempts one send. Must not log the message or the phone number. A thrown RuntimeException is treated as a transient failure. */
    Outcome send(Request request);
}
