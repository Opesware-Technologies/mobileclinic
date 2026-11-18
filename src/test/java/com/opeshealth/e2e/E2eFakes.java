package com.opeshealth.e2e;

import com.opeshealth.platform.application.WebhookPorts.WebhookHttpClient;
import com.opeshealth.platform.domain.WebhookUrlPolicy;
import java.net.InetAddress;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** No real network: the webhook HTTP port is a recording fake and host names resolve to a fixed documentation-independent public address. */
@TestConfiguration
class E2eFakes {
    record Sent(URI url, Map<String, String> headers, String body) {}

    /** Every delivery attempt of the whole test run, in order. */
    static final List<Sent> SENT = Collections.synchronizedList(new ArrayList<>());
    static volatile int statusToReturn = 200;

    @Bean @Primary
    WebhookHttpClient fakeWebhookHttpClient() {
        return new WebhookHttpClient() {
            @Override public Response post(URI url, Map<String, String> headers, String body, Duration timeout) {
                SENT.add(new Sent(url, Map.copyOf(headers), body));
                return new Response(statusToReturn);
            }
        };
    }

    /** Synthetic provider-webhook secrets for the callback receivers (never real values); any other reference falls through to the environment (fail closed). */
    static final Map<String, String> TEST_SECRETS = Map.of("OPES_PAYMENTS_WEBHOOK_SECRET", "test-payments-secret", "OPES_SMS_WEBHOOK_SECRET", "test-sms-secret",
            "OPES_WHATSAPP_APP_SECRET", "test-wa-secret", "OPES_WHATSAPP_VERIFY_TOKEN", "test-verify-token");

    @Bean @Primary
    com.opeshealth.platform.application.SecretResolver fakeSecretResolver() {
        var env = com.opeshealth.platform.application.SecretResolver.environment();
        return ref -> TEST_SECRETS.containsKey(ref) ? TEST_SECRETS.get(ref) : env.resolve(ref);
    }

    @Bean @Primary
    WebhookUrlPolicy fakeWebhookUrlPolicy() {
        return new WebhookUrlPolicy(host -> new InetAddress[] {InetAddress.getByAddress(host, new byte[] {8, 8, 8, 8})});
    }
}
