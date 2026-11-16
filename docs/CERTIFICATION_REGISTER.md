# Certification register (provider adapters)

> **VERIFICATION REQUIRED BEFORE CERTIFICATION.** The MTN MoMo Collection, Orange Money WebPay, Africa's Talking SMS and WhatsApp Cloud API adapters were written from the build
> agent's recollection of the providers' public documentation (no network access to the documentation at build time). Every endpoint path, header, status value and callback
> format must be checked against the providers' current published documentation and a live sandbox before any real tenant uses these adapters.
> The provider callback routes (`/api/v1/provider-callbacks/**`) are intentionally unauthenticated by login (providers cannot log in); they rely on a signed token and on re-querying
> the provider for the status. Security review of that design is required.

Each row: what the adapter implements, the public specification it follows, what is NOT verified. No adapter has been run against a live provider (no contract, no credentials in this repo);
all behaviour is tested against a deterministic loopback mock server shaped like the public docs. Certification against each provider's sandbox/UAT is an owner action.

| Provider / API | Adapter | Public source followed | Verified here | Not verified / owner action |
|---|---|---|---|---|
| MTN MoMo Collection (request-to-pay, status) | `MtnMomoCollectionProvider` | MTN MoMo Developer Portal, Collection API: `POST /collection/token/`, `POST /collection/v1_0/requesttopay` (X-Reference-Id, X-Target-Environment, X-Callback-Url, 202), `GET /collection/v1_0/requesttopay/{id}` (PENDING/SUCCESSFUL/FAILED, financialTransactionId) | mock server: headers, pending until SUCCESSFUL, fail/unreachable never success | MTN sandbox accepts EUR only; production currency/country enablement; callbacks are NOT signed by MTN, so the receiver uses a URL HMAC capability token (or a signing relay) and always re-queries status |
| Orange Money Web Payment | `OrangeMoneyWebPaymentProvider` | Orange Developer, OM WebPay: oauth `client_credentials`, `.../v1/webpayment` (pay_token, payment_url, notif_token), `.../v1/transactionstatus` (INITIATED/PENDING/EXPIRED/SUCCESS/FAILED, txnid), notif_url POST with notif_token | mock server: initiate, status mapping; notif_token compared as hash in receiver | country path segment, OUV sandbox currency, merchant onboarding; exact notif payload fields to confirm in UAT |
| Africa's Talking-style SMS | `AfricasTalkingSmsProvider` | Africa's Talking SMS API: `POST /version1/messaging` (apiKey header, form), statusCode 100/101/102 accepted, delivery report form (id, status, failureReason) | mock server: accepted / permanent / transient; report mapping Success->delivered | gateway does not sign reports: URL HMAC token used; sender id registration; other gateways may differ |
| WhatsApp Business Cloud API | `WhatsAppCloudProvider` | Meta Cloud API: `POST /{ver}/{phone-number-id}/messages`; webhooks `statuses[]` sent/delivered/read/failed; `X-Hub-Signature-256` HMAC-SHA256 with app secret; `hub.challenge` handshake | mock server send; status parsing; signature verify (tamper/wrong secret) | free text only inside the 24 h window; approved templates are not mapped from internal template codes; Graph version pin |

Cross-cutting: credentials are secret references resolved from the environment (`SecretResolver`), never stored or logged; webhook replay protection = timestamp window + stored event keys;
payments stay `pending` until the provider's status API confirms; 'delivered' only from a receipt for a 'sent' dispatch; opt-out re-checked at send time.
