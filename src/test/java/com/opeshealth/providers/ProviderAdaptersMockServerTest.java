package com.opeshealth.providers;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.patient_engagement.application.MessageProvider.ReceiptStatus;
import com.opeshealth.patient_engagement.application.NotificationProvider.Request;
import com.opeshealth.patient_engagement.domain.Delivery.*;
import com.opeshealth.patient_engagement.domain.Engagement.Channel;
import com.opeshealth.patient_engagement.infrastructure.providers.AfricasTalkingSmsProvider;
import com.opeshealth.patient_engagement.infrastructure.providers.WhatsAppCloudProvider;
import com.opeshealth.platform.infrastructure.provider.ProviderHttp;
import com.opeshealth.platform.application.WebhookSignatures;
import com.opeshealth.revenue_cycle.application.payments.PaymentProvider.*;
import com.opeshealth.revenue_cycle.infrastructure.payments.MtnMomoCollectionProvider;
import com.opeshealth.revenue_cycle.infrastructure.payments.OrangeMoneyWebPaymentProvider;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;

/** Deterministic sandbox mock server (loopback, JDK HttpServer) shaped like the public provider specs. No live call, no real credential. */
class ProviderAdaptersMockServerTest {
    static HttpServer srv;
    static String base;
    static final AtomicReference<String> mtnStatus = new AtomicReference<>("PENDING");
    static final AtomicReference<String> omStatus = new AtomicReference<>("PENDING");
    static final AtomicReference<String> lastHeaders = new AtomicReference<>("");

    static void reply(com.sun.net.httpserver.HttpExchange x, int code, String body) throws java.io.IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().add("Content-Type", "application/json");
        x.sendResponseHeaders(code, b.length == 0 ? -1 : b.length);
        if (b.length > 0) x.getResponseBody().write(b);
        x.close();
    }

    @BeforeAll
    static void start() throws Exception {
        srv = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        srv.createContext("/collection/token/", x -> reply(x, 200, "{\"access_token\":\"tok\",\"token_type\":\"access_token\",\"expires_in\":3600}"));
        srv.createContext("/collection/v1_0/requesttopay", x -> {
            if (x.getRequestMethod().equals("POST")) { lastHeaders.set(x.getRequestHeaders().getFirst("X-Reference-Id") + "|" + x.getRequestHeaders().getFirst("X-Target-Environment")); reply(x, 202, ""); }
            else reply(x, 200, "{\"status\":\"" + mtnStatus.get() + "\"" + (mtnStatus.get().equals("SUCCESSFUL") ? ",\"financialTransactionId\":\"FT123\"" : "") + "}");
        });
        srv.createContext("/oauth/v3/token", x -> reply(x, 200, "{\"access_token\":\"otok\"}"));
        srv.createContext("/orange-money-webpay/cm/v1/webpayment", x -> reply(x, 201, "{\"status\":201,\"pay_token\":\"PT\",\"payment_url\":\"https://pay.example/x\",\"notif_token\":\"NT\"}"));
        srv.createContext("/orange-money-webpay/cm/v1/transactionstatus", x -> reply(x, 200, "{\"status\":\"" + omStatus.get() + "\",\"txnid\":\"" + (omStatus.get().equals("SUCCESS") ? "MP1" : "") + "\"}"));
        srv.createContext("/version1/messaging", x -> {
            String b = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (b.contains("to=%2B0")) reply(x, 201, "{\"SMSMessageData\":{\"Recipients\":[{\"statusCode\":403,\"status\":\"InvalidPhoneNumber\"}]}}");
            else if (b.contains("to=%2B5")) reply(x, 503, "{}");
            else reply(x, 201, "{\"SMSMessageData\":{\"Recipients\":[{\"statusCode\":101,\"messageId\":\"ATXid_1\",\"status\":\"Success\"}]}}");
        });
        srv.createContext("/v20.0/PID/messages", x -> reply(x, 200, "{\"messages\":[{\"id\":\"wamid.1\"}]}"));
        srv.start();
        base = "http://127.0.0.1:" + srv.getAddress().getPort();
    }

    @AfterAll static void stop() { srv.stop(0); }

    final com.opeshealth.platform.application.SecretResolver secrets = ref -> "test-" + ref;   // fake values, never real
    final ProviderHttp http = new ProviderHttp(Duration.ofSeconds(2), Duration.ofSeconds(3));

    @Test void mtnPendingUntilProviderConfirms() {
        var p = new MtnMomoCollectionProvider(new MtnMomoCollectionProvider.Config(base, "sandbox", "s", "u", "k"), secrets, http);
        p.requestToPay(new CollectionRequest("ref-1", "INV-1", 1000, "XAF", "237000000000", "m", "n", "https://cb"));
        assertThat(lastHeaders.get()).isEqualTo("ref-1|sandbox");
        mtnStatus.set("PENDING");
        assertThat(p.status(new Lookup("ref-1", 1000, null)).state()).isEqualTo(com.opeshealth.revenue_cycle.application.payments.PaymentProvider.State.PENDING);
        mtnStatus.set("SUCCESSFUL");
        var s = p.status(new Lookup("ref-1", 1000, null));
        assertThat(s.state()).isEqualTo(com.opeshealth.revenue_cycle.application.payments.PaymentProvider.State.SUCCESSFUL);
        assertThat(s.providerTransactionId()).isEqualTo("FT123");
        mtnStatus.set("FAILED");
        assertThat(p.status(new Lookup("ref-1", 1000, null)).state()).isEqualTo(com.opeshealth.revenue_cycle.application.payments.PaymentProvider.State.FAILED);
    }

    @Test void orangeInitiateAndStatus() {
        var p = new OrangeMoneyWebPaymentProvider(new OrangeMoneyWebPaymentProvider.Config(base, base + "/oauth/v3/token", "cm", "a", "m", "https://r", "https://c", "fr"), secrets, http);
        var i = p.requestToPay(new CollectionRequest("o-1", "INV-1", 500, "XAF", "237000000000", null, null, "https://n"));
        assertThat(i.notifToken()).isEqualTo("NT");
        assertThat(i.providerToken()).isEqualTo("PT");
        omStatus.set("INITIATED");
        assertThat(p.status(new Lookup("o-1", 500, "PT")).state()).isEqualTo(com.opeshealth.revenue_cycle.application.payments.PaymentProvider.State.PENDING);
        omStatus.set("SUCCESS");
        assertThat(p.status(new Lookup("o-1", 500, "PT")).providerTransactionId()).isEqualTo("MP1");
        omStatus.set("EXPIRED");
        assertThat(p.status(new Lookup("o-1", 500, "PT")).state()).isEqualTo(com.opeshealth.revenue_cycle.application.payments.PaymentProvider.State.EXPIRED);
    }

    @Test void unreachableProviderIsUnavailableNotSuccess() {
        var p = new MtnMomoCollectionProvider(new MtnMomoCollectionProvider.Config("http://127.0.0.1:1", "sandbox", "s", "u", "k"), secrets, http);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> p.status(new Lookup("x", 1, null))).isInstanceOf(ProviderUnavailable.class);
    }

    @Test void smsOutcomesAndReports() {
        var p = new AfricasTalkingSmsProvider(new AfricasTalkingSmsProvider.Config(base, "u", "k", ""), secrets, http);
        assertThat(p.send(new Request("l", Channel.SMS, "+237000000000", "hi", null))).isEqualTo(new Accepted("ATXid_1"));
        assertThat(p.send(new Request("l", Channel.SMS, "+0123", "hi", null))).isInstanceOf(Permanent.class);
        assertThat(p.send(new Request("l", Channel.SMS, "+5123", "hi", null))).isInstanceOf(Transient.class);
        assertThat(AfricasTalkingSmsProvider.parseReport("id=ATXid_1&status=Success").get(0).status()).isEqualTo(ReceiptStatus.DELIVERED);
        assertThat(AfricasTalkingSmsProvider.parseReport("id=ATXid_1&status=Failed&failureReason=Absent+Subscriber").get(0).status()).isEqualTo(ReceiptStatus.FAILED);
        assertThat(AfricasTalkingSmsProvider.parseReport("id=ATXid_1&status=Sent").get(0).status()).isEqualTo(ReceiptStatus.SENT);
    }

    @Test void whatsappSendAndStatuses() {
        var p = new WhatsAppCloudProvider(new WhatsAppCloudProvider.Config(base, "v20.0", "PID", "T"), ref -> ref.equals("PID") ? "PID" : "t", http);
        assertThat(p.send(new Request("l", Channel.WHATSAPP, "+237000000000", "hi", null))).isEqualTo(new Accepted("wamid.1"));
        String body = "{\"entry\":[{\"changes\":[{\"value\":{\"statuses\":[{\"id\":\"wamid.1\",\"status\":\"delivered\",\"timestamp\":\"1\"},{\"id\":\"wamid.2\",\"status\":\"failed\",\"timestamp\":\"2\",\"errors\":[{\"code\":131026}]}]}}]}]}";
        var r = WhatsAppCloudProvider.parseStatuses(body);
        assertThat(r).hasSize(2);
        assertThat(r.get(0).status()).isEqualTo(ReceiptStatus.DELIVERED);
        assertThat(r.get(1).error()).isEqualTo("code_131026");
    }

    @Test void onlyClinicApprovedTemplatesLeave() {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        com.opeshealth.patient_engagement.application.MessageProvider inner = new com.opeshealth.patient_engagement.application.MessageProvider() {
            public Channel channel() { return Channel.SMS; }
            public Outcome send(Request r) { calls.incrementAndGet(); return new Accepted("m1"); }
        };
        var p = new com.opeshealth.patient_engagement.application.ApprovedTemplateProvider(inner, java.util.Set.of("appointment_reminder"));
        assertThat(p.send(new Request("l1", Channel.SMS, "+000000000", "x", "lab_result"))).isEqualTo(new Permanent("template_not_approved"));
        assertThat(p.send(new Request("l1", Channel.SMS, "+000000000", "x", null))).isEqualTo(new Permanent("template_not_approved"));
        assertThat(calls.get()).isZero();
        assertThat(p.send(new Request("l1", Channel.SMS, "+000000000", "x", "appointment_reminder"))).isInstanceOf(Accepted.class);
        assertThat(new com.opeshealth.patient_engagement.application.ApprovedTemplateProvider(inner, java.util.Set.of()).send(new Request("l1", Channel.SMS, "+000000000", "x", "appointment_reminder")))
                .isEqualTo(new Permanent("template_not_approved"));   // default: empty list = nothing transmitted
    }

    @Test void signatures() {
        byte[] b = "{\"a\":1}".getBytes(StandardCharsets.UTF_8);
        String h = "sha256=" + WebhookSignatures.hmacHex("s", b);
        assertThat(WebhookSignatures.verifyMetaSha256("s", h, b)).isTrue();
        assertThat(WebhookSignatures.verifyMetaSha256("s", h, "x".getBytes())).isFalse();
        assertThat(WebhookSignatures.verifyMetaSha256("other", h, b)).isFalse();
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        long ts = now.getEpochSecond();
        String sig = WebhookSignatures.signTimestamped("s", ts, "pay:t1:c1", "body");
        assertThat(WebhookSignatures.verifyTimestamped("s", "pay:t1:c1", "" + ts, sig, "body", now, Duration.ofMinutes(5))).isTrue();
        assertThat(WebhookSignatures.verifyTimestamped("s", "pay:t1:c1", "" + ts, sig, "body", now.plusSeconds(600), Duration.ofMinutes(5))).isFalse();   // stale = replay window
        assertThat(WebhookSignatures.verifyTimestamped("s", "pay:t1:c1", "" + ts, sig, "tampered", now, Duration.ofMinutes(5))).isFalse();
        assertThat(WebhookSignatures.verifyTimestamped("s", "pay:t2:c1", "" + ts, sig, "body", now, Duration.ofMinutes(5))).isFalse();   // bound to tenant + resource: no cross-tenant replay
        assertThat(WebhookSignatures.verifyUrlToken("s", "pay:t:c", WebhookSignatures.urlToken("s", "pay:t:c"))).isTrue();
        assertThat(WebhookSignatures.verifyUrlToken("s", "pay:t:c2", WebhookSignatures.urlToken("s", "pay:t:c"))).isFalse();
    }
}
