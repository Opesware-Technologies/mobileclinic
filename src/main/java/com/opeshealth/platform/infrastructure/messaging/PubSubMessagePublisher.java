package com.opeshealth.platform.infrastructure.messaging;

import com.google.cloud.pubsub.v1.Publisher;
import com.google.protobuf.ByteString;
import com.google.pubsub.v1.PubsubMessage;
import com.opeshealth.platform.application.MessagePublisherPort;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Google Cloud Pub/Sub adapter. Honors PUBSUB_EMULATOR_HOST via the Publisher builder supplied by the caller. */
public class PubSubMessagePublisher implements MessagePublisherPort {
    private final Publisher publisher;

    public PubSubMessagePublisher(Publisher publisher) {
        this.publisher = publisher;
    }

    @Override
    public void publish(String eventId, String tenantId, String eventType, String jsonPayload, Map<String, String> attributes) {
        PubsubMessage.Builder m = PubsubMessage.newBuilder()
                .setData(ByteString.copyFromUtf8(jsonPayload))
                .putAttributes("eventId", eventId)
                .putAttributes("tenantId", tenantId)
                .putAttributes("eventType", eventType);
        attributes.forEach(m::putAttributes);
        try {
            publisher.publish(m.build()).get(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (Exception e) {
            throw new IllegalStateException("Pub/Sub publish failed", e);
        }
    }
}
