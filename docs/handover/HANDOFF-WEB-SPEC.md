# "Continue on another device": web spec (for the desktop session)

Backend and mobile are on branch `feat/handoff`. The web is NOT built there. This document gives the web everything it needs. All endpoints are in `openapi/opes-v1.json`; the generated types are in `src/api/generated/opes-v1.d.ts` and the SDK operations in `sdk/typescript/src/operations.ts`.

## Ground rules

- **Pairing never signs anyone in.** The PC must already be signed in. The phone must be signed in as the same user, in the same tenant. The server binds every check to the caller's token: actor, tenant and allowed facilities. The web never sends a user id.
- **Flag and roles.** Everything is behind the tenant flag `api.mobile_practitioner`. When the flag is off, every endpoint returns 404 and the web hides the feature.
  - Pairing, links and transfers allow `admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer`. Any other role gets 403.
  - Drafts and the editing lease are `clinician` only.
- **Errors** are RFC 9457 problem+json:
  - 400 invalid
  - 403 role or facility
  - 404 not found, or another user's object (never revealed)
  - 409 state conflict
  - 412 If-Match mismatch
  - 422 business rule
  - 429 rate limited, with a `Retry-After` header
- **Session binding.** When the access token has an OIDC `sid` claim, the server stores it on the pairing and the link:
  - `GET /pairings/{id}` only answers the browser session that created the pairing.
  - `GET /transfers/pending?target=pc` only returns transfers over links made from this session (plus links without a sid).
  - Keep sending the same token family. No extra header is needed.
- **No caching.** Responses that carry a code use `Cache-Control: no-store`. Never persist the code in storage or logs.

## 1. "Pair phone" screen (PC)

Where: user menu, then "Pair phone" (EN) / "Associer le téléphone" (FR). Show it when the flag is on and the user has one of the six roles.

1. On open, call `POST /api/v1/platform/handoff/pairings` with no body. The server reads `User-Agent`, the client IP and `sid` itself.
   - 201:
     ```json
     { "pairingId": "uuid", "code": "ABCD2345", "qrPayload": "medicabria://pair?p=<uuid>&c=ABCD2345",
       "matchNumber": 47, "expiresAt": "ISO", "pc": { "browser": "Chrome", "os": "Windows", "label": "Chrome · Windows", "ip": "…", "requestedAt": "ISO" } }
     ```
   - 429 (5 per 10 min per user): show "Too many pairing attempts, try again in N s", using `Retry-After`.
2. Render:
   - a QR code of `qrPayload`, at least 240 px, with a quiet zone. Use an existing QR library if the web has one; otherwise pin an exact version.
   - the code as `ABCD-2345`, monospace, large, with a "Copy" button.
   - a countdown to `expiresAt` (120 s).
   - the line "Your phone will ask you to tap this number:" followed by the **match number**, very large (≥ 48 px). Show it from the start; the phone shows 3 choices once it claims.
   - helper text: "Open Medicabria on your phone, signed in as you, then Me → Linked devices → Pair a new PC, or scan this code with the phone camera."
3. Poll `GET /api/v1/platform/handoff/pairings/{pairingId}` every 2 s while the tab is visible (pause on `visibilitychange` hidden). Stop when the status is final.
   - Response:
     ```json
     { "pairingId", "status": "pending|claimed|approved|denied|burned|expired", "expiresAt", "phoneLabel": "Pixel 8"|null, "linkId": "uuid"|null, "version" }
     ```
   - `pending`: keep the QR and code.
   - `claimed`: replace the QR with "Confirm on your phone: tap **47**" plus `phoneLabel`. Keep the number visible. The expiry is renewed by 120 s at claim time.
   - `approved`: "Phone linked ✓ (Pixel 8)". Store `linkId` in memory and close after 2 s. Linked devices refresh.
   - `denied`: "Pairing refused on the phone." Offer "Start again".
   - `burned`: "Pairing cancelled (wrong number or too many attempts). Start again." Offer "Start again".
   - `expired`: "Code expired." Offer "New code", which repeats step 1.
4. Closing the dialog only stops polling. There is no cancel endpoint; the code simply expires.

## 2. Incoming transfer toast (phone → PC)

- While the web is signed in and the user has at least one active link (`GET /links` returns items), poll `GET /api/v1/platform/handoff/transfers/pending?target=pc` every 5 s, only while the tab is visible.
  - Response: `{ "items": [Transfer] }`, at most 20, newest first, each one still pending and less than 5 min old.
  - A `Transfer` is:
    ```json
    { "transferId", "linkId", "target": "pc", "resource": { "type": "encounter|treatment|progress_note", "id", "version" }, "step": "history"|null,
      "facilityId", "createdAt", "expiresAt", "acceptedAt": null, "version" }
    ```
- Show each unseen transfer once (de-duplicate by `transferId` in memory) as a toast: "Continue on this PC: {Consultation|Treatment|Progress note} from {phone}", with buttons **Open** and **Dismiss**.
  - Dismiss is client-only; the transfer expires by itself.
- **Open**: call `POST /api/v1/platform/handoff/transfers/{transferId}/acceptance`.
  - 200 returns the Transfer with `acceptedAt`.
  - The server re-checks access to the resource's facility.
  - 403: "You no longer have access to this facility."
  - 409: "Already opened or expired."
- Routing after acceptance:
  - `encounter`:
    - First try `GET /api/v1/outpatient-clinical/encounters/{id}/draft`. On 200 it is a consultation not yet recorded: open the consult tab (`setCurrentTab('consult')`) for the draft's `patientId`, pre-fill it from `form`, jump to `step`, and keep `version` for If-Match.
    - On 404 it is a recorded encounter: open its read view at `step`.
  - `treatment`: `GET /api/v1/outpatient-clinical/treatments/{id}/draft`, then open the consult tab on its treatment/prescription step (form from `form`).
  - `progress_note`: `GET /api/v1/outpatient-clinical/progress-notes/{id}/draft`, then open the note editor (form = `{template, subjective, objective, assessment, plan}`).
  - `step` is a free token (`^[a-z0-9_-]{1,60}$`). Agree the step names with mobile: `history`, `exam`, `diagnosis`, `treatment`, `review` for consultations. Today mobile sends `review` for a recorded encounter and `null` for notes. Ignore unknown steps (open the first step).

## 3. "Send to phone" (PC → phone)

- On the consult, treatment and progress-note editors, add a **Send to phone** button. Show it only when at least one active link exists; otherwise show "Pair phone".
  1. Save first:
     - Encounter or treatment: `PUT …/{encounters|treatments}/{id}/draft` with If-Match.
     - Progress note: `PUT …/progress-notes/{id}/draft` with If-Match.
     - Use the returned `version`.
  2. Then call `POST /api/v1/platform/handoff/transfers`:
     - Header: `Idempotency-Key: <uuid>`, required. Keep it for retries of the same click.
     - Body: `{ "linkId": "<link>", "target": "phone", "resource": { "type": "encounter|treatment|progress_note", "id": "<id>", "version": <version> }, "step": "<current step or null>" }`
     - 201 returns a Transfer. Toast "Sent to {phoneLabel}. Open it on the phone within 5 minutes."
     - 409: "This link is no longer active." Refresh the links.
- With several links, show a small menu of `phoneLabel`s. The default is the newest link.
- Mobile today:
  - opens `progress_note` in its note editor and `encounter` in the read-only encounter view
  - shows "can only be continued on a PC" for `treatment`, because mobile has no consultation or treatment editor yet

## 4. Server drafts, editing banner and heartbeat (PC)

### Drafts

| Resource | Path |
|---|---|
| Encounter not yet recorded | `/api/v1/outpatient-clinical/encounters/{draftId}/draft` |
| Treatment | `/api/v1/outpatient-clinical/treatments/{draftId}/draft` |
| Progress note | `/api/v1/outpatient-clinical/progress-notes/{noteId}/draft` |

- **Encounter and treatment.** `draftId` is a client-generated UUID made when the consult form opens.
  - Start the draft with `PUT` and no If-Match: `{ "patientId": "...", "step": "history", "form": { …structured consult form… } }`. Returns 201 with `ETag: "1"`.
  - Every later `PUT` needs `If-Match: "<version>"`. The body is `{ "step": "...", "form": {...} }`; `patientId` cannot change.
  - Errors:
    - wrong version: 412
    - missing If-Match: 400
    - closed draft: 409
    - `form` over 64 KB: 400
  - When the consultation is recorded (`POST /encounters`, unchanged), close the draft with `PUT { "step": "review", "form": {...}, "status": "submitted" }`. When abandoned, use `"status": "discarded"`.
  - The recorded encounter gets its own id; the draft is not the encounter.
- **Progress note.** This reuses the existing draft note.
  - Create it with `POST /api/v1/outpatient-clinical/progress-notes` (unchanged).
  - Autosave with `PUT …/progress-notes/{id}/draft`, header `If-Match: "<note version>"`, body `{ "step": null, "form": { "template": "soap|ward_round|procedure|free", "subjective", "objective", "assessment", "plan" } }`. At least one section is required.
  - The note's version is the ETag. Signing (`POST …/{id}/sign`, If-Match) then uses the latest version.
  - Only the author may edit (422). A signed note returns 409.
- **GET** on any of the three returns:
  ```json
  { "kind", "id", "patientId", "facilityId", "step", "form", "status": "open|submitted|discarded", "updatedAt", "version",
    "lease": { "deviceLinkId", "device": "pc|phone", "deviceLabel", "expiresAt" } | null }
  ```
  It also sends the header `ETag: "<version>"`.
- **Autosave:** debounce 1.5 s after the last edit, and save on blur and before navigation. On 412, stop autosaving and show "This draft changed on another device", with **Load latest** (GET, then replace the form) and **Keep mine**. Keep mine does a GET for the version, then PUTs your form with that version; label this button clearly, because it overwrites the other device's work.

### Editing lease

- Endpoint: `POST …/{encounters|treatments|progress-notes}/{id}/draft/lease` with body `{ "deviceLinkId": "<link>", "device": "pc", "takeOver": false }`.
  - 200: `{ "deviceLinkId", "device", "deviceLabel", "expiresAt" }`. The lease lasts 60 s.
  - 409 with `detail: "being edited on Pixel 8"` when the other device holds it.
  - 404 when the link is not active.
- Only use the lease when the PC has a link. A PC with no link edits without a lease.
- **Heartbeat** every 20 s while the editor is open and the tab is visible.
- **Banner:** on 409, or when `GET …/draft` shows `lease.device == "phone"` with `expiresAt` in the future, show a sticky warning banner "Now editing on {deviceLabel}" with **Take over here**. That button sends the same POST with `"takeOver": true`; the server audits it.
  - While the banner shows, make the form read-only. If-Match still protects against lost updates.
- Poll `GET …/draft` every 15 s while the banner shows, so it clears when the phone stops (the lease lapses after 60 s).

## 5. Linked devices (web settings)

- Settings → Security → "Linked devices":
  - `GET /api/v1/platform/handoff/links` returns `{ items: [{ "linkId", "pcLabel", "pcBrowser", "pcOs", "phoneLabel", "createdAt", "expiresAt", "revokedAt", "currentSession", "version" }] }`. Only active links are listed (max 50). `currentSession` is true when the link was made from this browser session.
  - Show `phoneLabel`, then "linked {createdAt} · until {expiresAt}". Mark the row "this browser" when `currentSession` is true.
  - **Sign out** on a row: `POST /api/v1/platform/handoff/links/{linkId}/revocation`. Returns 200 with the link; it is idempotent.
  - **Sign out of all linked devices**: confirm, then `POST /api/v1/platform/handoff/links/revocation-all`. Returns `{ "revoked": n }`.
- Links expire 12 h after approval (configurable, `opes.handoff.link-ttl-hours`, capped at 12).

## 6. Revoke on web sign-out

- In the web sign-out handler, before the token is dropped, call `POST /api/v1/platform/handoff/links/revocation-all`.
  - This is best effort: ignore 403 and 404 (flag off or role).
  - The mobile app does the same on its sign-out.
- After revocation, the phone's pending-transfer poll stops returning items. Its lease calls 404, so the banner disappears.

## 7. Other endpoints (phone side, for reference)

- `POST /api/v1/platform/handoff/pairings/claim` `{ "code", "deviceLabel" }` returns `{ "pairingId", "expiresAt", "pc": {browser, os, label, ip, requestedAt}, "choices": [n, n, n] }`.
  - 10 per minute per IP.
  - Three failed claims burn the pairing.
  - Another user's code returns 404.
- `POST …/pairings/{id}/approve` `{ "number": 47 }` returns a DeviceLink.
  - A wrong number returns 422 and burns the pairing.
- `POST …/pairings/{id}/deny` returns the Pairing with status `denied`.

## 8. Strings (EN / FR)

| Key | EN | FR |
|---|---|---|
| pairPhone | Pair phone | Associer le téléphone |
| pairIntro | Open Medicabria on your phone, signed in as you, and scan this code or type it. | Ouvrez Medicabria sur votre téléphone, connecté(e) avec votre compte, puis scannez ce code ou saisissez-le. |
| matchHint | Your phone will ask you to tap this number | Votre téléphone vous demandera de toucher ce nombre |
| neverSignsIn | Pairing never signs anyone in. | L’association ne connecte jamais personne. |
| confirmOnPhone | Confirm on your phone: tap {n} | Confirmez sur votre téléphone : touchez {n} |
| linked | Phone linked | Téléphone associé |
| expired | Code expired | Code expiré |
| burned | Pairing cancelled. Start again. | Association annulée. Recommencez. |
| denied | Pairing refused on the phone. | Association refusée sur le téléphone. |
| sendToPhone | Send to phone | Envoyer vers le téléphone |
| sentToPhone | Sent to {phone}. Open it there within 5 minutes. | Envoyé vers {phone}. Ouvrez-le dans les 5 minutes. |
| continueHere | Continue on this PC | Continuer sur ce PC |
| nowEditingOn | Now editing on {device} | En cours de modification sur {device} |
| takeOverHere | Take over here | Reprendre ici |
| changedElsewhere | This draft changed on another device | Ce brouillon a été modifié sur un autre appareil |
| loadLatest | Load latest | Charger la dernière version |
| linkedDevices | Linked devices | Appareils associés |
| signOutAll | Sign out of all linked devices | Déconnecter tous les appareils associés |

## 9. Web tests to add

- The pairing dialog renders the QR, the code and the number; polling stops on approved, denied, burned or expired; it pauses when the tab is hidden.
- The pending poll de-duplicates transfers; Open calls acceptance and routes by type/step; 403 and 409 show messages.
- Send to phone saves first with If-Match, then posts the transfer with an Idempotency-Key.
- Autosave on 412 shows the conflict banner; Load latest replaces the form.
- The lease banner appears on 409 or on a lease held by the phone; Take over sends `takeOver: true`; heartbeat runs every 20 s while visible.
- Sign-out calls revocation-all before dropping the token.
