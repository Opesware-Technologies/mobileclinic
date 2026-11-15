# Offline devices: how sync authenticates (v1) - STATUS: AWAITING APPROVAL

Complements `SYNC_PROTOCOL.md` (also awaiting approval; `opes.sync.enabled` defaults false). This document defines authentication only. It introduces
no clinical rule: every point that would be one is listed under "Owner decisions". Nothing here is switched on by this PR.

## 1. Which credential: the USER token, not a device token
`POST /api/v1/sync/push` and `GET /api/v1/sync/pull` are authenticated exactly like every other route: the bearer of the signed-in user, verified by the
identity bridge (tenant and facility scope from the server-side membership in the membership-enforced modes, D240; from signed claims otherwise). There is **no device token** in v1.

Reasons: clinical and financial records must name a person (A7 of the threat model); a device credential would be a long-lived secret on hardware that gets
lost (M31); the facility filter of pull and the facility check of push already come from the user's membership. A device registry (inventory, remote
wipe flag, per-device revocation) may be added later as an ADDITIONAL check, never as a replacement for the user token.

## 2. Working offline
- Signing in requires the network once. Afterwards the SPA works against local storage; no backend token is needed to read or queue.
- Each queued operation is stored with the subject (Firebase uid) of the signed-in user, the facility and a client timestamp. The timestamp is data only.
- The queue is bound to the subject that created it. If another user signs in on the same device, the client does NOT push the previous user's queue under
  the new token: it keeps it, labelled, until that user signs in again or a supervisor decides (O-2).
- Tokens cannot be refreshed offline (Firebase refresh needs the network, and so does an exchange in option B). An expired token offline is normal and is
  not an error state for the UI.

## 3. Reconnecting
1. The SPA refreshes the ID token (Firebase SDK; option B: then exchanges it). If the refresh fails because the account was disabled in Firebase, the user
   must sign in again; the queue is kept.
2. Pull first, then push in batches (`SYNC_PROTOCOL.md`), each request with a currently valid token. Token validity is judged by the SERVER clock (M30).
3. A 401 during a batch: refresh once and retry the same batch with the SAME `opId`s (idempotent). A second 401: stop and show "sign in again".
4. A push answered with the header `X-Opes-Account-Status: suspended`: the batch WAS applied (owner decision O-1); tell the user the account is suspended, keep pushing the rest of the queue, do not pull.
5. A 403 during a batch: stop. Nothing of that batch was applied. The UI states that the account has no access (suspended user, removed facility,
   deprovisioned tenant) and keeps the queue (O-1).

## 4. Revocation
| Event | Effect online | Effect on an offline device |
|---|---|---|
| Admin suspends the membership | next request is 403 (membership-enforced modes; at token expiry in claim mode), except sync push | local work continues until reconnect; then the queue is pushed and ACCEPTED with a warning (O-1), pull and everything else are 403 |
| Facility removed from the membership | changes for that facility are `REJECTED` by sync rule 4 | same, at push time |
| Tenant deprovisioned | 403 | 403 at reconnect, including sync push |
| Tenant subscription suspended | staff keep working, `identity/me` carries the warning `tenant_suspended` (owner decision) | same; sync continues |
| Device lost | owner suspends the membership AND revokes the Firebase sessions of that user (runbook) | data already on the device is protected only by the device (O-3) |

The server never trusts a device to enforce revocation; the device only learns about it when it reconnects.

## 5. Attribution
The server attributes each applied change to the authenticated user of the push. The client-recorded subject of the operation must equal the pushing
subject (the client enforces it; a mismatch is a client defect and such operations are not sent). A server-side `recordedBy` check needs a protocol field
and is deferred to the approval of `SYNC_PROTOCOL.md`.

## 6. Owner decisions (nothing below is implemented or assumed)
- **O-1 DECIDED by the owner (2026-11-14, D247 amended):** the offline work of a user who was suspended before reconnecting IS synchronised to the server; the user is warned and the account is kept, never deleted. Implementation in the membership-enforced modes: a suspended user is accepted on `POST /api/v1/sync/push` only (response header `X-Opes-Account-Status: suspended`; the device must show the warning), every other route stays 403, so the device can deliver its queue but cannot pull or read. All queued work is accepted (the server cannot verify when a record was created). Switch: `opes.security.identity.suspended-user-offline-sync=refuse` restores the refusal.
- **O-2** Shared tablets: may a supervisor push another user's retained queue, and how is that recorded.
- **O-3** Local data protection on devices (device encryption, screen lock, maximum offline period before the app locks, local wipe on sign-out).
- **O-4** Maximum time a device may work offline before it must re-authenticate (no limit is enforced today).
