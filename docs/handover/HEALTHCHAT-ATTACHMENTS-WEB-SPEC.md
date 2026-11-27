# Health Chat attachments: web spec (for the desktop / web session)

The backend and mobile app ship file attachments in Health Chat (clinical secure messaging) on branch `feat/health-chat-attachments`. This spec covers what the web Health Chat needs to match. The mobile session did not touch the web app.

## API (flag `api.secure_comms`; roles: admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier)
Base: `/api/v1/patient-engagement/clinical-messaging`

| Method | Path | Notes |
|---|---|---|
| GET | `/attachment-policy` | `maxBytes`, `imagesEnabled`, `documentsEnabled`, `imageTypes`, `documentTypes`, `maxPerMessage`, `maxImageSide`, `sharePatientData`, `shareOther`, `version` (ETag). Show the limits in the attach menu. |
| PUT | `/attachment-policy` | Admin only, `If-Match`. Fields are optional: `maxBytes` (100 KB-25 MB), `imagesEnabled`, `documentsEnabled`, `maxPerMessage` (1-10), `sharePatientData`, `shareOther`. Add it to the messaging settings page. |
| POST | `/conversations/{id}/attachments` | Raw body (not multipart). `Content-Type` is `image/jpeg`, `image/png` or `application/pdf`. Headers: `Idempotency-Key` (required) and `X-File-Name` (percent-encoded UTF-8). Returns 201 `CmAttachment`, 413 when the file is too large, 415 for a wrong or mismatched type (HEIC included). Use `XMLHttpRequest` `upload.onprogress` for the progress bar. |
| POST | `/conversations/{id}/messages` | New optional `attachments: string[]` with the caller's own unsent upload ids. A message may consist of files only. |
| GET | `/attachments/{id}` | Metadata, checked again on every call. Returns 404 when the caller is not a current member or the file is outside their visible history. |
| GET | `/attachments/{id}/content` | Inline view. `?download=true` sends `Content-Disposition: attachment` and returns 403 when the share policy does not allow it. |
| GET | `/attachments/{id}/thumbnail` | JPEG at most 320 px. Images only. |

`CmMessage.attachments[]` gives `id`, `kind` (image/document), `contentType`, `fileName`, `byteSize`, `width`, `height`, `uploaderName`, `hasThumbnail` and `canShare`.

## UI to build
1. Composer attach menu: the existing in-app record option, plus "Image" and "PDF" file inputs (`accept="image/jpeg,image/png,application/pdf"`). Show the limits line. Check type and size on the client before uploading.
2. Each pending file shows its name, size and a progress bar, with Cancel (`xhr.abort()`), Retry (same Idempotency-Key) and Remove. Send stays disabled until every file is uploaded.
3. In the thread, images appear as thumbnails and PDFs as a document card (name, "PDF", size).
4. Image viewer: a lightbox with zoom.
5. PDF viewer: fetch with the bearer token, make a `blob:` URL and show it in an `<iframe sandbox>` or `<object>` in the same tab. Do not use `target=_blank` to an API URL, because the token must never go in a URL.
6. Download or share: offer it only when `canShare` is true, using `?download=true`. By default it is off for chats with a patient and off for all other chats.
7. Never cache file bytes in IndexedDB, localStorage or a service worker. The server already answers `no-store`.
8. EN and FR strings: reuse the mobile wording in `mobile/src/messaging/strings.ts` (keys `attach*`, `file*`, `upload*`, `pdfNoViewer`, `shareBlocked`).

## Notes
- The server re-encodes every image, which removes EXIF and GPS data and applies the EXIF orientation. It also scales the long side down to at most 4096 px.
- Every upload, view, thumbnail and download is in the audit trail as IMPORT_DATA or EXPORT_DATA. For a chat with a patient, each access also goes to a disclosure port. That port is a no-op until PR #356 (the disclosure log) merges.
- When #358/#356 bring purpose-of-use, the web should ask for a purpose before opening a patient file. The disclosure port already has a `purpose` argument.
