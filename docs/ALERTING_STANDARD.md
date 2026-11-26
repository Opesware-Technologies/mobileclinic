# Alerting standard (server contract for the mobile app)

Source of truth in code: `PushNotificationSender.ANDROID_CHANNELS`, `PushNotificationSender.severity(key)`,
`PushNotificationSender.channel(key, severity)` and `PushNotificationSender.iosInterruptionLevel(...)`
(`src/main/java/com/opeshealth/platform/application/push/PushNotificationSender.java`).
The same list is served at `GET /api/v1/platform/push-alert-settings` (`androidChannels`, admin only).

## Severities

| severity  | iOS `interruptionLevel`                                                                 | iOS sound                         | Expo priority |
|-----------|------------------------------------------------------------------------------------------|-----------------------------------|---------------|
| emergency | `critical` only if the tenant switched it on AND the build has Apple's critical-alerts entitlement (`opes.push.ios-critical-entitlement=true`); otherwise `time-sensitive` | `{critical:true,name:"default",volume:1}` when critical, else `"default"` | high |
| urgent    | `time-sensitive`                                                                         | `"default"`                       | high          |
| important | `active`                                                                                 | `"default"`                       | high          |
| routine   | `passive`                                                                                | none (silent)                     | normal        |

Exception: roster keys (`shift.*`, `time_off.*`, channel `shifts`) keep their existing behaviour: iOS `active` with sound `"default"`.

`time-sensitive` needs the iOS Time Sensitive Notifications capability in the build (native change).
`critical` needs Apple's critical-alerts entitlement (request to Apple, native change). Both default OFF.

## Android channels the app MUST create (ids are exact)

| channelId | severity  | AndroidImportance | sound     | bypassDnd | name EN          | name FR              |
|-----------|-----------|-------------------|-----------|-----------|------------------|----------------------|
| emergency | emergency | MAX               | default   | true      | Emergency codes  | Codes d'urgence      |
| stat      | urgent    | MAX               | default   | false     | Critical results | Résultats critiques  |
| urgent    | urgent    | HIGH              | default   | false     | Urgent alerts    | Alertes urgentes     |
| important | important | HIGH              | default   | false     | Important        | Important            |
| messages  | important | HIGH              | default   | false     | Messages         | Messages             |
| shifts    | routine   | HIGH              | default   | false     | Shifts           | Gardes               |
| default   | routine   | DEFAULT           | (none)    | false     | Medicabria       | Medicabria           |

`stat`, `urgent`, `messages`, `shifts`, `default` keep their ids; `emergency` and `important` are new.
`bypassDnd` on `emergency` takes effect only where the user granted Do Not Disturb access; verification required per facility policy.

## Key -> severity -> channel

| message key prefix                         | severity  | channelId |
|--------------------------------------------|-----------|-----------|
| `emergency.*`                              | emergency | emergency |
| `result.critical_*`                        | urgent    | stat      |
| `news2.*`                                  | urgent    | urgent    |
| `message.*`, `chat.*`                      | important | messages  |
| `result.*`, `imaging.*`, `medication.*`, `task.*`, `referral.*` | important | important |
| `shift.*`, `time_off.*`                    | routine   | shifts    |
| anything else                              | routine   | default   |

## Payload rule (no PHI)

Every push has exactly: `to`, `title` ("Medicabria"), `body` (generic text from `PushNotificationSender.TEXT`), `sound`,
`interruptionLevel`, `channelId`, `priority`, `data: { key, severity }`. Never a patient name, id, result, location or code meaning.
The app fetches details after sign-in. The staff feed (`GET /api/v1/platform/my-notifications`) adds `severity` per entry.

## Emergency codes: examples (NOT seeded)

Nothing is seeded. The rows below are illustrations only, **disabled, verification required — set per facility**.
Each facility defines its own codes, meanings, audiences and response text.

| code (example) | labelEn (example)       | severity  | audienceRoles (example)     | enabled |
|----------------|-------------------------|-----------|-----------------------------|---------|
| EX-ARREST      | Example: cardiac arrest | emergency | clinician, triage_nurse     | false   |
| EX-FIRE        | Example: fire           | emergency | admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier | false |
