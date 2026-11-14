# Offline sync protocol (v1) — STATUS: AWAITING APPROVAL

Implementation exists behind feature flag `opes.sync.enabled` (default **false**). Do not enable before this design is approved.

## Goals
Replace the unconsumed browser `sync_queue` with an incremental, idempotent, per-entity-versioned protocol.

## Endpoints (`/api/v1/sync`, JWT required, tenant taken from the token)
- `POST /push` body `{ "changes": [ { "opId", "entity", "recordId", "facilityId?", "baseVersion", "action": "UPSERT|DELETE", "payload" } ] }`
- `GET /pull?cursor=<serverSeq>&limit=<n>` returns `{ "records": [...], "nextCursor" }` (cursor pagination, filtered by the allowed facilities in the token).

## Rules
1. **Idempotency**: `opId` (client UUID) is stored per tenant. A replay returns the original result without re-applying.
2. **Versions**: every (tenant, entity, recordId) has a server version starting at 1. A change applies only if `baseVersion` equals the current version (0 for a new record). Otherwise the result is `CONFLICT` with the server version, and the client resolves and re-pushes.
3. **Never auto-merge**: entities `medication_order`, `medication_administration`, `invoice`, `payment` and `stock_receipt` (D124) (plus any in `opes.sync.review-entities`) never get a silent merge. A version mismatch creates a `pending` row in `platform.sync_review_queue` for human review, and the server record is NOT changed.
4. **Facility access control**: a change for a facility outside the token's allowed facilities is `REJECTED`.
5. **Deletes** are tombstones (version increments, `deleted=true`).
6. **Ordering**: per record only. No cross-record ordering guarantee.
7. **Conflict policy per entity** is a configurable placeholder (default: reject on mismatch). Clinical owners must choose per-entity rules (see CLINICAL_REVIEW_TODO.md).

## Results per change
`APPLIED(version)`, `DUPLICATE`, `CONFLICT(serverVersion)`, `REVIEW_QUEUED(reviewId)`, `REJECTED(reason)`.

## Open questions for approval
Per-entity conflict rules, tombstone retention, maximum batch size (default 100), client clock handling.

## Authentication (8A)
How a device authenticates, what happens offline, on reconnect and on revocation is defined in `OFFLINE_AUTH_PROTOCOL.md` (AWAITING APPROVAL): the user token, never a device token.
