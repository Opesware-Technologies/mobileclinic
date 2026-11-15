# Idempotency

Creating operations take the header `Idempotency-Key` (maximum 128 characters). Sending the same key with the same request returns the original result and creates nothing twice; the same key with a different request is rejected with `409`.

- Generate one key per intended action (a UUID is fine) and reuse it when retrying after a timeout or a network error.
- Where the header is required and missing, the server answers `400`.
- Webhook subscription creation follows the same rule; a replayed creation does not show the signing secret again (it is shown once).

## Operations that require the header (59)

- `POST /api/v1/diagnostics/lab-orders`
- `POST /api/v1/diagnostics/pathology-records`
- `POST /api/v1/diagnostics/procedure-records`
- `POST /api/v1/diagnostics/radiology-studies`
- `POST /api/v1/governance/change-requests`
- `POST /api/v1/governance/forms`
- `POST /api/v1/governance/forms/{id}/submissions`
- `POST /api/v1/governance/terminology-concepts`
- `POST /api/v1/governance/workflow-rules`
- `POST /api/v1/hospital-operations/administrations`
- `POST /api/v1/hospital-operations/admission-requests`
- `POST /api/v1/hospital-operations/bookings`
- `POST /api/v1/hospital-operations/check-ins`
- `POST /api/v1/hospital-operations/resources`
- `POST /api/v1/inpatient-acute/admissions`
- `POST /api/v1/inpatient-acute/icu-flowsheets`
- `POST /api/v1/orders-medication/dispensations`
- `POST /api/v1/orders-medication/medication-orders`
- `POST /api/v1/orders-medication/stock-lots`
- `POST /api/v1/outpatient-clinical/clinician-inbox-tasks`
- `POST /api/v1/outpatient-clinical/encounters`
- `POST /api/v1/outpatient-clinical/follow-ups/{id}/escalate-to-consult`
- `POST /api/v1/outpatient-clinical/preconsults`
- `POST /api/v1/outpatient-clinical/remote-consults`
- `POST /api/v1/patient-access/consent-records`
- `POST /api/v1/patient-access/insurance-policies`
- `POST /api/v1/patient-access/merge-requests`
- `POST /api/v1/patient-access/patients`
- `POST /api/v1/patient-engagement/notification-templates`
- `POST /api/v1/patient-engagement/notifications`
- `PUT /api/v1/platform/control-plane/tenants/{id}/api-flags/{module}`
- `DELETE /api/v1/platform/control-plane/tenants/{id}/api-flags/{module}`
- `POST /api/v1/platform/webhooks/subscriptions`
- `POST /api/v1/public-health/public-health-alerts`
- `POST /api/v1/research-ctms/deid-exports`
- `POST /api/v1/research-ctms/licensing-agreements`
- `POST /api/v1/research-ctms/licensing-agreements/{facilityId}/cash-payouts`
- `POST /api/v1/research-ctms/licensing-agreements/{facilityId}/in-kind-claims`
- `POST /api/v1/research-ctms/pipelines`
- `POST /api/v1/revenue-cycle/cashier-shifts`
- `POST /api/v1/revenue-cycle/catalogue-items`
- `POST /api/v1/revenue-cycle/gateway-logs`
- `POST /api/v1/revenue-cycle/invoices`
- `POST /api/v1/revenue-cycle/invoices/{id}/payments`
- `POST /api/v1/revenue-cycle/journal-entries`
- `POST /api/v1/revenue-cycle/letters-of-guarantee`
- `POST /api/v1/revenue-cycle/payer-conventions`
- `POST /api/v1/revenue-cycle/payment-gateways`
- `POST /api/v1/revenue-cycle/tariff-prices`
- `POST /api/v1/specialties/dental/records`
- `POST /api/v1/specialties/ent/records`
- `POST /api/v1/specialties/hiv-program-records`
- `POST /api/v1/specialties/oncology/records`
- `POST /api/v1/specialties/oncology/regimens`
- `POST /api/v1/specialties/ophthalmology/records`
- `POST /api/v1/specialties/pregnancy-records`
- `POST /api/v1/workforce/payslips`
- `POST /api/v1/workforce/staff-employees`
- `POST /api/v1/workforce/staff-shifts`
