# Webhooks

Subscribe an HTTPS endpoint to events from the event catalogue ([events.md](events.md)). Webhooks are enabled per tenant by the flag `api.webhooks` (default off).

## Subscriptions

- The URL must be `https`, must not contain credentials, and must resolve to a public internet address. Private, loopback, link-local, carrier-grade NAT, documentation and multicast ranges and internal host names are refused. The check runs at registration and again before every delivery.
- `eventTypes` lists catalogue event types (no wildcards). A subscription receives only events created after the subscription.
- Subscriptions are never hard-deleted: set `status` to `disabled` (or `paused`).
- The signing secret is returned once when the subscription is created or its secret is rotated. Only an encrypted copy and a fingerprint are stored.

## Delivery

Each event is sent as `POST` with `Content-Type: application/json` and these headers:

| Header | Content |
|---|---|
| `Opes-Signature` | `t=<unix seconds>,v1=<hex>` where `v1 = HMAC-SHA256(secret, t + "." + raw body)` |
| `Opes-Event-Id` | event id; deduplicate on it (delivery is at-least-once) |
| `Opes-Event-Type` | event type |
| `Opes-Delivery-Id` | id of the delivery record |

Body (identifiers and metadata only; no clinical or personal values are ever included):

```json
{ "id": "<event id>", "type": "patient_access.patient.registered", "schemaVersion": 1, "occurredAt": "2026-01-01T00:00:00Z",
  "tenantId": "<tenant>", "facilityId": "<facility or null>", "data": { "aggregateType": "patient", "aggregateId": "<id>" } }
```

Fetch the current state of the record through the corresponding API with your own credentials; that call is authorised and audited like any other.

## Verifying a signature

Recompute the HMAC over `t + "." + body` using the raw request body, compare in constant time, and reject timestamps more than 5 minutes from your clock (replay protection).

```python
import hmac, hashlib, time
def verify(secret: str, header: str, body: bytes, tolerance: int = 300) -> bool:
    parts = dict(p.split('=', 1) for p in header.split(','))
    t = int(parts['t'])
    if abs(time.time() - t) > tolerance:
        return False
    expected = hmac.new(secret.encode(), f'{t}.'.encode() + body, hashlib.sha256).hexdigest()
    return hmac.compare_digest(expected, parts['v1'])
```

A receiver must answer with a 2xx status. Anything else (including redirects and timeouts) is a failed attempt.

## Retries and dead letters

A failed delivery is retried with exponential backoff (delay doubles after each failure up to a cap). After the maximum number of attempts it becomes `dead`. The schedule values are configuration placeholders owned by the platform operator. Every attempt is recorded in an append-only log (status code, error, duration). `POST /api/v1/platform/webhooks/deliveries/{id}/redeliver` starts a fresh cycle for a `dead` or `delivered` delivery; earlier attempts stay in the log.

## Endpoints

- `GET /api/v1/platform/webhooks/deliveries`: listWebhookDeliveries
- `GET /api/v1/platform/webhooks/deliveries/{id}`: getWebhookDelivery
- `POST /api/v1/platform/webhooks/deliveries/{id}/redeliver`: redeliverWebhook
- `GET /api/v1/platform/webhooks/event-types`: listWebhookEventTypes
- `GET /api/v1/platform/webhooks/subscriptions`: listWebhookSubscriptions
- `POST /api/v1/platform/webhooks/subscriptions`: createWebhookSubscription
- `GET /api/v1/platform/webhooks/subscriptions/{id}`: getWebhookSubscription
- `PUT /api/v1/platform/webhooks/subscriptions/{id}`: updateWebhookSubscription
- `POST /api/v1/platform/webhooks/subscriptions/{id}/rotate-secret`: rotateWebhookSecret
