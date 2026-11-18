package com.opeshealth.revenue_cycle.application.payments;

/**
 * Port towards a mobile-money collection provider. The adapter only talks to the provider; it never writes a payment. A collection stays PENDING until
 * {@link #status} (a server-to-server query to the provider) answers SUCCESSFUL: a callback body, a redirect or a client claim is never proof of payment.
 * Adapters must bound their own network time and must not log the payer number, tokens or keys.
 */
public interface PaymentProvider {
    /** Provider display name, equal to {@code revenue_cycle.payment.provider} and {@code Gateways.PROVIDERS}. */
    String name();

    /** Starts a collection (request-to-pay / web payment). Throws {@link ProviderRejected} (permanent) or {@link ProviderUnavailable} (retryable). */
    Initiation requestToPay(CollectionRequest request);

    /** Authoritative state of a collection, read from the provider. */
    StatusResult status(Lookup lookup);

    /** @param referenceId our idempotency/reference id (MTN X-Reference-Id UUID; Orange order_id), unique per attempt. */
    record CollectionRequest(String referenceId, String externalId, long amount, String currency, String payerMsisdn, String payerMessage, String payeeNote, String callbackUrl) {}

    /** @param providerToken pay_token (Orange) / null (MTN); @param notifToken the callback token the provider will echo (Orange), null for MTN; @param redirectUrl customer payment page (Orange), null for MTN */
    record Initiation(String providerToken, String notifToken, String redirectUrl) {}

    record Lookup(String referenceId, long amount, String providerToken) {}

    enum State { PENDING, SUCCESSFUL, FAILED, EXPIRED }

    /** @param providerTransactionId the provider's own transaction id (MTN financialTransactionId, Orange txnid); required for SUCCESSFUL. */
    record StatusResult(State state, String providerTransactionId, String reason) {
        public StatusResult {
            if (state == State.SUCCESSFUL && (providerTransactionId == null || providerTransactionId.isBlank())) throw new IllegalArgumentException("a successful collection needs the provider transaction id");
        }
    }

    class ProviderRejected extends RuntimeException { public ProviderRejected(String code) { super(code); } }
    class ProviderUnavailable extends RuntimeException {
        public ProviderUnavailable(String code, Throwable cause) { super(code, cause); }
        public ProviderUnavailable(String code) { super(code); }
    }
}
