# Mobile gap scan 2 — branch feat/mobile-ux-polish

Scope: every staff role (clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier, accountant, admin, saas_admin), patient, and demo mode.
Method: code read of app/** and src/**, role matrix (src/auth/roles.ts) against openapi/opes-v1.json, `npm run audit:ui` (demo export, 320x640 and larger, EN/FR).
Status column: FIXED = fixed on this branch (JS-only). OPEN = listed for later.

## High

| # | Screen / area | Issue | Proposed fix | Status |
|---|---|---|---|---|
| H1 | All composers / forms with a bottom action bar (patient compose + reply, handover, progress note, register, dispense, profile, swap / time-off sheets) | Action bar sat under the Android nav bar / iPhone home indicator and behind the keyboard on Android edge-to-edge (adjustResize no longer resizes) | KeyboardFrame (KAV 'padding' iOS / 'height' Android, offset measured from window top) in Screen; ActionBar pads safe-area bottom + 12 pt, 12 pt when keyboard up; Sheet same | FIXED (f464953e) |
| H2 | Push (Android 8+) | Server sends channels `stat`, `urgent`, `messages` that the app never created: those pushes were silently dropped | PUSH_CHANNELS single list, created at start | FIXED (8e1e163e) |
| H3 | Notifications (all staff roles) | Feed lived in the Inbox tab; nurse / pharmacist / lab / radiographer / cashier got an Inbox tab only for it; More also had a "Notifications" row pointing to an admin-only page (403 for everyone else = dead end) | Header bell on every tab root, Notifications screen, Inbox = clinical tasks; admin log moved under Notifications | FIXED |
| H4 | Patient | No notifications at all in the app (portal has no per-user inbox) | Bell + feed built from messages, results, imaging, visits within 48 h, bills, clinic reminders | FIXED (gap noted below, B1) |
| H5 | Staff home | Shift section cramped: long one-line subtitle with role, facility and all colleague names; no status; two actions | Compact card: time, ward, status chip, one action | FIXED |
| H6 | Shifts › swap request detail | Raw `Error.message` shown in an Empty state | ProblemView (localised, retry) | FIXED |
| H7 | Compact buttons (queue Call/Serve/Vitals, discard draft, withdraw, cancel request, dispense line toggle) | 36 pt high (+4 pt slop) — under the 44 pt minimum | compact = 44 pt minHeight | FIXED |
| H8 | Pharmacy dispense line toggle | Button announced as "+" / "✓" | accessibilityLabel "<drug>: select line to dispense" (EN/FR) | FIXED |
| H9 | Demo mode (all roles, 50 audit:ui failures) | Icon on the amber demo banner fails the "icon on coloured background" rule on every screen | Banner is text-only (the word DEMO carries the meaning) | FIXED |
| H10 | Staff clinical messaging (clinician, nurse) | Backend has `/patient-engagement/secure-comms/threads*` (threads, messages, closures) but the staff app has no Health Chats screen; "new clinical messages" cannot reach the bell feed unless the server writes them to my-notifications | Staff Health Chats (list, thread, composer) — larger feature; Inbox now links Health Chats to Notifications (f9446f1d); threads still missing | OPEN |
| H11 | Dynamic Type | MAX_FONT_SCALE = 1.4: at OS scale 2.0 text stays at 1.4x | Raise to 2.0 and fix wrapping (coordinator item B) | FIXED (1439cef3: 2.0x, in-app Text size, high contrast) |

## Medium

| # | Screen / area | Issue | Proposed fix | Status |
|---|---|---|---|---|
| M1 | Shift notifications | Server push keys `shift.*`, `time_off.*` are push-only on feat/staff-my-shifts; unclear whether they are also written to GET /platform/my-notifications (so they may not appear in the bell list) | Backend: write workforce events to the in-app feed too | OPEN (backend) |
| M2 | My shifts (all roles) | Backend `/workforce/my-shifts*` lives only on feat/staff-my-shifts; this branch carries the mobile part. Merge order: staff-my-shifts before or with this branch | Merge order | OPEN (process) |
| M3 | notification-admin/[id] | No RequireScreen, but it checks canOpen and shows NotAvailable (no raw 403) | Switch to RequireScreen for consistency (item C) | FIXED (f9446f1d) |
| M4 | Shift screens | No RequireScreen / unavailable state when the workforce API flag is off: list shows a generic error | isUnavailable -> NotAvailable | OPEN |
| M5 | accountant, saas_admin | No bell (no my-notifications for these roles) and home shows only legacy tiles; no billing screen for accountant although `billing` allows it | Accountant billing list; server: add roles to my-notifications | OPEN |
| M6 | Patient | `/platform/my-subscription`, no notification read state for portal | Backend: portal inbox with read state | OPEN (backend) |
| M7 | Staff Inbox tab | No badge after the feed moved to the bell | Badge = pending tasks from inbox summary | OPEN |
| M8 | Font scale tests | RNW tests cannot simulate OS font scale; card test asserts no fixed widths / no clamp on the time at 320 pt | Native snapshot at fontScale 2.0 once B lands | OPEN |

## Low

| # | Screen | Issue | Fix | Status |
|---|---|---|---|---|
| L1 | About | "Identity" row untranslated | "Sign-in server" / "Serveur de connexion" | FIXED |
| L2 | Handover new | "SBAR" section title (acronym, same in FR) | Keep, add subtitle | OPEN |
| L3 | eMAR / Meds tab | "PRN" badge literal (same in FR clinical usage) | Keep or localise "Si besoin" | OPEN |
| L4 | Patient home | Unused `Grid` import (lint warning) | Remove | OPEN |
| L5 | Patient Me | No About row | Added under Account & settings | FIXED |

## Notes
- Every change above is JS-only (no native dependency added): OTA-able.
- audit:ui: see the final report for the run outcome.
- audit:ui first run was exported from the code BEFORE af604dfc: 351 violations, every one the demo-banner "icon on coloured background" rule (fixed in af604dfc). Re-run needed to confirm zero.
