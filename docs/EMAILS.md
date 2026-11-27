# Application e-mails

Every e-mail the Medicabria application (Spring Boot API) sends, what triggers it, who receives it and where its template lives.
All of them use one branded layout and are sent as `multipart/alternative` (plain text + HTML).

## The e-mails

| Kind (`platform.email_log.kind`) | Trigger | Recipient | BCC copy | Language | Template |
|---|---|---|---|---|---|
| `inquiry_notice` | A website form is stored: `POST /api/v1/public/contact-inquiries` or `/signup-requests` | `OPES_INTAKE_NOTIFY_TO` (team inbox). Reply-To = the submitter | none (it already goes to the team) | EN (shows the submitter's language) | `EmailTemplates#internalNotice` |
| `inquiry_ack` | Same submission, after it is stored | The submitter's address (contact e-mail, or the sign-up form's administrator e-mail). Reply-To = team inbox | `OPES_EMAIL_COPY_TO` | EN or FR, from the page language the SPA sends (`language`); default EN with a short FR line | `EmailTemplates#acknowledgement` |
| `welcome_tenant_admin` | A platform admin provisions a tenant (`POST /api/v1/platform/control-plane/tenants`) with an administrator e-mail | `adminEmail` of the provisioning request | `OPES_EMAIL_COPY_TO` | EN with a short FR line | `EmailTemplates#welcome` |
| `welcome_staff` | A tenant admin creates a user membership with the optional `email` (`POST /api/v1/platform/user-memberships`) | That `email` (not stored) | `OPES_EMAIL_COPY_TO` | EN with a short FR line | `EmailTemplates#welcome` |

Content:

- **Acknowledgement** ("We received your request" / "Nous avons bien reçu votre demande"): reference code, what was asked (request type, organisation or
  facility), what happens next (reply within 1 business day; for a sign-up request: we set up the facility and send the sign-in details; the 90-day trial
  starts at first sign-in), WhatsApp button, and for every request that is not already a trial request a "Start your 90-day free trial" button
  (`<base>/signup`). The subject carries nothing the visitor typed except the reference code.
- **Welcome**: facility name, role, sign-in e-mail, "Sign in" button (`<base>/login`), first steps (sign in, complete the profile, two-step verification,
  mobile app), help contacts. **Never a password, a token or a sign-in link with a secret.**
- **Team notice**: every submitted field, the message (escaped, line breaks kept), a "Reply to" button; subject format unchanged since PR #389:
  `[Medicabria] New <label> from <name> (<organisation>)`.

## Layout and images

- Layout: `src/main/resources/email/layout.html` (header with the logo on a white band, navy/teal bar, body, navy footer with the seal,
  "Medicabria IHIS · Developed by Opes Health Systems", medicabria@opeshealthsystems.com, WhatsApp +237 670 416 238, the site, and why the
  recipient got the e-mail). Building blocks (headings, facts table, numbered steps, bulletproof VML buttons): `EmailHtml`.
- E-mail-safe: table layout, inline CSS, 600px max width, system font stack (no web fonts), no background images, alt text on every image.
  Primary buttons amber `#F59E0B` with navy text, secondary teal `#008A6E`; navy `#0B2545` / `#10345F`.
- Images are PNG (e-mail clients do not reliably show WebP), served by the website: `public/email/logo.png` (600px wide, transparent) and
  `public/email/seal.png` (240px), referenced as `<OPES_PUBLIC_BASE_URL>/email/logo.png` and `/email/seal.png`.
- Safety: every variable is HTML-escaped (`EmailHtml.esc`); only the body slot of the layout is inserted raw and it is always built from the escaping
  helpers. Names given by administrators are reduced to one line. Addresses are validated before anything is sent.

Previews rendered with sample data: [`docs/email-previews/`](email-previews/) (`.html` to open in a browser, `.txt` = the plain-text part).
Regenerate with `mvn test -Dtest=BrandedEmailsTest -Demail.previews.regen=true`.

## Delivery rules

- Sent **after the commit**, out of the request path, on a small bounded executor, with a bounded retry (`opes.website-intake.mail-attempts`, default 3,
  backoff 5 s x attempt). A mail problem never fails or rolls back the request or the account creation.
- Acknowledgements: at most **one per submitter address per 10 minutes** (case-insensitive; the limiter keeps only a salted hash), never for a filled
  honeypot or an address that fails validation (the request is refused before anything is stored). Outcome in `platform.website_inquiry.ack_status`:
  `SENT`, `FAILED`, `SKIPPED` (SMTP not configured), `LIMITED` (rate limited); the team notice keeps `notify_status`.
- Without `SMTP_HOST` / `SMTP_USER` nothing is sent and every message is logged `SKIPPED`.
- Not audited in the governance chain (neither was the PR #389 notice); the e-mail log below is the record.

## Email log (SaaS admin)

`platform.email_log` (migration `V60820`, platform-global, forced RLS) stores every message: kind, recipient, BCC, Reply-To, subject, **the exact HTML and
text that were sent**, language, related reference (inquiry reference, tenant id, or `tenant/subject`), status `QUEUED` / `SENT` / `FAILED` / `SKIPPED`,
attempts, last error (failure type only, never a secret) and sent time.

- API (saas_admin, platform_admin; everyone else 403): `GET /api/v1/platform/email-log?kind&status&q&cursor&limit` (no bodies) and
  `GET /api/v1/platform/email-log/{id}` (with `htmlBody` / `textBody`). Read only, `Cache-Control: no-store`.
- SPA: Platform console > Operations > **Email log** (`platform-email-log`): filterable table and a detail view that shows the HTML **only inside a
  sandboxed iframe** (`sandbox=""`, `srcdoc`: no scripts, no same-origin), plus the text version. No resend.
- **Retention: keep 12 months.** The application never deletes (no DELETE grant); purge older rows as the database owner, for example monthly:
  `DELETE FROM platform.email_log WHERE created_at < now() - interval '12 months';` (run as the owner with `SET LOCAL app.email_log = 'writer'`,
  since forced RLS applies to the owner too).

## Not in this log: Keycloak e-mails

Password reset, e-mail verification and other identity e-mails are sent by **Keycloak** itself (its own SMTP settings and theme in
`config/keycloak/themes/medicabria/email`), not by the application, so they do not appear in the e-mail log.

## Environment

| Variable | Default | Meaning |
|---|---|---|
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD` | -, `465` | Hostinger SMTP (465 = implicit SSL, other ports STARTTLS). Blank host or user = nothing sent. Password from the secret manager only. |
| `OPES_INTAKE_MAIL_FROM` | `SMTP_USER` | From address (shown as "Medicabria"). |
| `OPES_INTAKE_NOTIFY_TO` | `medicabria@opeshealthsystems.com` | Team inbox: receives the notice; Reply-To of e-mails to others. |
| `OPES_EMAIL_COPY_TO` | `medicabria@opeshealthsystems.com` | BCC copy of every acknowledgement and welcome e-mail. Empty = no copy. |
| `OPES_WELCOME_EMAILS_ENABLED` | `true` | `false` turns both welcome e-mails off. |
| `OPES_PUBLIC_BASE_URL` | `https://medicabria.com` | Where the images and the sign-in / sign-up links point. |
| `OPES_WEBSITE_INTAKE_HASH_SALT` | dev salt (warning) | Keys the stored submitter hash and the acknowledgement limiter. |

All are wired in `deploy/compose/docker-compose.yml` and documented in `deploy/compose/.env.example`.
