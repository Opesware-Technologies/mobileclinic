package com.opeshealth.platform.application;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The event types a webhook may subscribe to: exactly the entries of docs/events/domain-events-v1.json (put on the classpath as /events/domain-events-v1.json). */
public final class WebhookEventCatalogue {
    public static final String RESOURCE = "/events/domain-events-v1.json";
    private final Set<String> types;

    public WebhookEventCatalogue(Set<String> types) { this.types = Set.copyOf(types); }

    public static WebhookEventCatalogue fromClasspath() {
        try (InputStream in = WebhookEventCatalogue.class.getResourceAsStream(RESOURCE)) {
            if (in == null) throw new IllegalStateException("event catalogue missing from classpath: " + RESOURCE);
            JsonNode root = JsonMapper.builder().build().readTree(in);
            Set<String> out = new LinkedHashSet<>();
            for (JsonNode module : root.get("modules")) for (JsonNode e : module) out.add(e.get("eventType").asString());
            return new WebhookEventCatalogue(out);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read event catalogue", e);
        }
    }

    public boolean contains(String eventType) { return types.contains(eventType); }

    public List<String> all() { return new ArrayList<>(new java.util.TreeSet<>(types)); }
}
