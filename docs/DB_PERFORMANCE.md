# Database performance and index review (D300-D303, D390-D392)

Scope: 3-month, 4-clinic trial. Data is small, but the design must not collapse when it grows. Everything below was measured with
`src/test/java/com/opeshealth/platform/DbPerformanceTest.java` on embedded PostgreSQL (Zonky, PG 16), **as the NOBYPASSRLS app role `opes_app`
with `app.tenant_id` bound**, so the RLS predicate is part of every plan. Data is synthetic (`generate_series`), nothing real.

## Synthetic volume (4 tenants)
20,000 patients (5,000 each, 2% archived, 10% organisation-wide), 20,000 preconsults (2% waiting), 50,000 encounters, 10,000 follow-ups (5% pending),
20,000 lab orders (4% pending), 8,000 stock lots, 20,000 stock movements, 20,000 invoices (10% unpaid), **200,000 outbox rows** (2% unpublished),
**100,000 sync rows**, **100,000 audit entries**, 20,000 idempotency keys, 20,000 webhook deliveries (1% due), 200 user memberships, 40 roles.
Pass 6O (D390) adds, per tenant (x4): 500 staff, 6,000 payslips (500 x 12 months, the last month draft), 10,000 shifts (50 users, non-overlapping),
1,000 resources, 10,000 bookings (10% cancelled), 2,000 public health alerts, 5,000 licence ledger rows, 5,000 scrubbing log rows, 100 de-identification
pipelines, 5,000 export jobs, 3,000 pregnancy and 3,000 HIV programme records, 20,000 chat messages (200 channels), 100 notification templates,
20,000 SMS log rows (2% failed), 20 wards, 500 beds, 5,000 admissions, 30,000 nursing notes, 2,000 tariff prices, 20,000 journal entries, 50 payer
conventions, 5,000 letters of guarantee, 3,000 cashier shifts, 5,000 sync review items (10% pending), 25 webhook subscriptions, 20 API clients, 100 API keys
and 50,000 API usage events (about 90 days). All strings are synthetic (`'Staff ' || md5(...)`, `example.test`), never real-looking PHI.
Queries run with a facility scope clause (`facility_id is null or facility_id in (?)`) exactly as the repositories build them.

## How the guard works
`DbPerformanceTest` runs `EXPLAIN (ANALYZE, BUFFERS, VERBOSE, FORMAT JSON)` (second, warm run) for 104 hot queries copied from the Jdbc repositories (37 in D300, 67 added in D390) and FAILS if
- a query reads a table with more than 1,000 estimated rows with a **Seq Scan**, or
- a query does a full **Sort** of more than 1,000 input rows (the ORDER BY or keyset order is not index supported).

It also asserts `platform.current_tenant_id()` is `STABLE` and that a tenant-scoped read without any explicit tenant predicate still gets the RLS tenant
condition as an index condition. A query may only be exempted through `ALLOWED_GAPS` (each entry names its decision, D390 or D391); the test also fails when an
allow-listed query has become index supported, so the list cannot go stale. The report is written to `target/db-performance-report.md`; `-Dopes.perf.before=true` leaves the `__perf_` migrations out and
writes `target/db-performance-before.md` (that is how the "before" column below was captured). **When you add a hot query, add it to `hotQueries()`.**

## Queries, plans before / after, timings (ms, warm, on the volume above)
| query | plan before | ms | plan after | ms |
|---|---|---|---|---|
| patient.directory (default page) | Sort > BitmapHeap patient > BitmapOr > Bitmap Idx patient_facility_idx > Bitmap Idx patient_facility_idx (**Sort of 4900 rows (order not index supported)**) | 3.21 | Idx patient_directory_page_idx | 0.11 |
| patient.directory (next page, keyset) | Sort > BitmapHeap patient > BitmapOr > Bitmap Idx patient_facility_idx > Bitmap Idx patient_facility_idx | 1.67 | Idx patient_directory_page_all_idx | 0.03 |
| patient.directory (text search) | Sort > BitmapHeap patient > BitmapOr > Bitmap Idx patient_facility_idx > Bitmap Idx patient_facility_idx (**Sort of 1038 rows (order not index supported)**) | 5.26 | Idx patient_directory_page_idx | 0.31 |
| patient.by phone | Idx patient_phone_idx | 0.03 | Idx patient_phone_idx | 0.07 |
| patient.clinic number exists | Aggregate > Idx patient_clinic_number_uq | 0.34 | Aggregate > Idx patient_clinic_number_uq | 0.30 |
| patient.by national health id | Idx patient_national_id_idx | 0.03 | Idx patient_national_id_idx | 0.04 |
| preconsult.waiting queue | Sort > BitmapHeap preconsult > Bitmap Idx preconsult_queue_idx | 0.26 | Sort > BitmapHeap preconsult > Bitmap Idx preconsult_queue_idx | 0.19 |
| preconsult.waiting queue (keyset) | Sort > Idx preconsult_queue_idx | 0.04 | Idx preconsult_waiting_page_idx | 0.03 |
| encounter.of patient | Sort > Idx encounter_patient_idx | 0.05 | Idx encounter_patient_page_idx | 0.05 |
| follow_up.by status | Sort > BitmapHeap follow_up > Bitmap Idx follow_up_status_idx | 0.20 | Sort > BitmapHeap follow_up > Bitmap Idx follow_up_status_idx | 0.26 |
| follow_up.all | Sort > BitmapHeap follow_up > Bitmap Idx follow_up_status_idx (**Sort of 2500 rows (order not index supported)**) | 1.59 | Idx follow_up_page_idx | 0.06 |
| lab_order.by status | Sort > BitmapHeap lab_order > Bitmap Idx lab_order_status_idx | 0.36 | Sort > BitmapHeap lab_order > Bitmap Idx lab_order_status_idx | 0.40 |
| lab_order.by patient | Sort > Idx lab_order_patient_idx | 0.05 | Idx lab_order_patient_page_idx | 0.03 |
| lab_order.all (keyset) | Sort > Idx lab_order_patient_idx | 0.33 | Idx lab_order_page_idx | 0.03 |
| stock_lot.FEFO | Incremental Sort > Idx stock_lot_expiry_idx | 0.09 | Idx stock_lot_fefo_page_idx | 0.11 |
| stock_lot.FEFO (keyset) | Incremental Sort > Idx stock_lot_expiry_idx | 0.15 | Idx stock_lot_fefo_page_idx | 0.09 |
| stock_lot.by name | Sort > BitmapHeap stock_lot > Bitmap Idx stock_lot_expiry_idx (**Sort of 2000 rows (order not index supported)**) | 2.00 | Idx stock_lot_name_page_idx | 0.08 |
| stock_movement.of lot | IdxOnly stock_movement_lot_idx | 0.03 | IdxOnly stock_movement_lot_idx | 0.03 |
| invoice.by patient | Sort > Idx invoice_patient_idx | 0.04 | Idx invoice_patient_page_idx | 0.03 |
| invoice.by status | Sort > BitmapHeap invoice > Bitmap Idx invoice_status_idx | 0.80 | Sort > BitmapHeap invoice > Bitmap Idx invoice_status_idx | 0.77 |
| invoice.all (keyset) | Sort > Idx invoice_status_idx | 0.29 | Idx invoice_page_idx | 0.03 |
| outbox.unpublished fetch (relay) | LockRows > Idx outbox_unpublished_idx | 0.34 | LockRows > Idx outbox_unpublished_idx | 0.32 |
| outbox.after cursor by event type | Sort > Seq Scan on outbox_events (**Sort of 10000 rows (order not index supported), outbox_events (~200000 rows)**) | 22.81 | Incremental Sort > IdxOnly outbox_tenant_type_feed_idx | 0.16 |
| outbox.after cursor (webhook feed) | Sort > Seq Scan on outbox_events (**Sort of 50000 rows (order not index supported), outbox_events (~200000 rows)**) | 45.29 | Incremental Sort > IdxOnly outbox_tenant_feed_idx | 0.12 |
| sync.pull by cursor | Idx sync_records_seq_idx | 0.27 | Idx sync_records_seq_idx | 0.29 |
| audit.page (newest first) | Idx audit_seq_uq | 0.06 | Idx audit_seq_uq | 0.07 |
| audit.page by actor | Idx audit_seq_uq | 0.19 | Idx audit_seq_uq | 0.20 |
| audit.chain scan/verify | Idx audit_seq_uq | 0.53 | Idx audit_seq_uq | 0.70 |
| audit.by entity | Sort > BitmapHeap audit_entry > Bitmap Idx audit_entry_entity_ix | 0.12 | Sort > BitmapHeap audit_entry > Bitmap Idx audit_entry_entity_ix | 0.14 |
| idempotency.lookup | Idx idempotency_keys_pkey | 0.04 | Idx idempotency_keys_pkey | 0.03 |
| webhook_delivery.pick-up due | LockRows > Sort > Nested Loop > Idx webhook_deliveries_due_idx > Seq Scan on webhook_subscriptions | 0.20 | LockRows > Sort > Nested Loop > Idx webhook_deliveries_due_idx > Seq Scan on webhook_subscriptions | 0.20 |
| webhook_delivery.list | IdxOnly webhook_deliveries_list_idx | 0.06 | IdxOnly webhook_deliveries_list_idx | 0.06 |
| roles.list | Sort > Seq Scan on roles | 0.03 | Sort > Seq Scan on roles | 0.03 |
| role_permissions.list | Sort > Seq Scan on role_permissions | 0.02 | Sort > Seq Scan on role_permissions | 0.01 |
| role_assignment.roles of subject | Subquery Scan > Unique > Sort > Idx role_assignment_events_subject_idx | 0.04 | Subquery Scan > Unique > Sort > Idx role_assignment_events_subject_idx | 0.04 |
| user_membership.per-request lookup | Seq Scan on user_memberships | 0.09 | Seq Scan on user_memberships | 0.03 |
| tenant.ai flag | Seq Scan on tenants | 0.02 | Seq Scan on tenants | 0.02 |
| workforce.staff list | Sort > BitmapHeap staff_employee > Bitmap Idx staff_number_uq | 0.57 | Sort > BitmapHeap staff_employee > Bitmap Idx staff_number_uq | 0.45 |
| workforce.staff list (keyset) | Sort > BitmapHeap staff_employee > Bitmap Idx staff_number_uq | 0.28 | Sort > BitmapHeap staff_employee > Bitmap Idx staff_number_uq | 0.19 |
| workforce.staff by status | Sort > BitmapHeap staff_employee > Bitmap Idx staff_number_uq | 0.32 | Sort > BitmapHeap staff_employee > Bitmap Idx staff_number_uq | 0.22 |
| workforce.staff text search | Sort > BitmapHeap staff_employee > Bitmap Idx staff_number_uq | 0.53 | Sort > BitmapHeap staff_employee > Bitmap Idx staff_number_uq | 0.31 |
| workforce.payslips list | Sort > BitmapHeap payslip > Bitmap Idx payslip_number_uq (**Sort of 6000 rows (order not index supported)**) | 5.30 | Idx payslip_page_idx | 0.06 |
| workforce.payslips list (keyset) | Sort > BitmapHeap payslip > Bitmap Idx payslip_number_uq (**Sort of 5500 rows (order not index supported)**) | 5.06 | Idx payslip_page_idx | 0.06 |
| workforce.payslips of employee | Sort > BitmapHeap payslip > Bitmap Idx payslip_employee_period_uq | 0.07 | Sort > BitmapHeap payslip > Bitmap Idx payslip_employee_period_uq | 0.05 |
| workforce.payslips by status | Sort > BitmapHeap payslip > Bitmap Idx payslip_number_uq | 4.04 | Idx payslip_page_idx | 0.05 |
| workforce.shifts list | Idx shift_start_idx | 0.06 | Idx shift_start_idx | 0.06 |
| workforce.shifts of user | Sort > BitmapHeap shift > Bitmap Idx shift_pkey | 3.77 | Sort > BitmapHeap shift > Bitmap Idx shift_pkey | 2.95 |
| workforce.shifts in window | Sort > BitmapHeap shift > Bitmap Idx shift_pkey | 2.33 | Sort > BitmapHeap shift > Bitmap Idx shift_pkey | 2.66 |
| workforce.shift overlap check | Aggregate > BitmapHeap shift > Bitmap Idx shift_no_overlap_per_user | 0.28 | Aggregate > BitmapHeap shift > Bitmap Idx shift_no_overlap_per_user | 0.31 |
| hospital_ops.resources list | Sort > BitmapHeap resource > Bitmap Idx resource_pkey | 0.68 | Idx resource_page_idx | 0.05 |
| hospital_ops.resources by category | Sort > BitmapHeap resource > Bitmap Idx resource_pkey | 0.67 | Sort > BitmapHeap resource > Bitmap Idx resource_pkey | 0.38 |
| hospital_ops.bookings list | Sort > BitmapHeap booking > Bitmap Idx booking_pkey (**Sort of 10000 rows (order not index supported)**) | 6.14 | Idx booking_page_idx | 0.12 |
| hospital_ops.bookings list (keyset) | Sort > BitmapHeap booking > Bitmap Idx booking_resource_idx (**Sort of 1439 rows (order not index supported)**) | 1.84 | Idx booking_page_idx | 0.07 |
| hospital_ops.bookings of resource | Sort > BitmapHeap booking > Bitmap Idx booking_resource_idx | 0.05 | Sort > BitmapHeap booking > Bitmap Idx booking_resource_idx | 0.05 |
| hospital_ops.bookings of patient | Sort > Idx booking_patient_idx | 0.05 | Sort > Idx booking_patient_idx | 0.03 |
| hospital_ops.bookings in window | Sort > BitmapHeap booking > Bitmap Idx booking_pkey | 3.91 | Sort > BitmapHeap booking > Bitmap Idx booking_pkey | 2.52 |
| hospital_ops.booking overlap check | Sort > BitmapHeap booking > Bitmap Idx booking_resource_idx | 0.06 | Sort > BitmapHeap booking > Bitmap Idx booking_resource_idx | 0.13 |
| public_health.alerts list | Incremental Sort > Idx alert_published_idx | 0.08 | Incremental Sort > Idx alert_published_idx | 0.08 |
| public_health.alerts list (keyset) | Incremental Sort > Idx alert_published_idx | 0.08 | Incremental Sort > Idx alert_published_idx | 0.10 |
| public_health.alerts by category | Incremental Sort > Idx alert_published_idx | 0.08 | Incremental Sort > Idx alert_published_idx | 0.13 |
| research.licence ledger of facility | Incremental Sort > Idx licence_ledger_facility_idx | 0.10 | Incremental Sort > Idx licence_ledger_facility_idx | 0.08 |
| research.scrubbing log | IdxOnly scrubbing_log_time_idx | 0.06 | IdxOnly scrubbing_log_time_idx | 0.07 |
| research.scrubbing log (keyset) | IdxOnly scrubbing_log_time_idx | 0.03 | IdxOnly scrubbing_log_time_idx | 0.04 |
| research.scrubbing log by category | Idx scrubbing_log_time_idx | 0.10 | Idx scrubbing_log_time_idx | 0.15 |
| research.pipelines (active) | Sort > Seq Scan on deid_pipeline | 0.20 | Sort > Seq Scan on deid_pipeline | 0.12 |
| research.export jobs | Idx export_job_time_idx | 0.09 | Idx export_job_time_idx | 0.06 |
| research.export jobs by status | Idx export_job_time_idx | 0.45 | Idx export_job_time_idx | 0.32 |
| specialties.pregnancy list | Sort > BitmapHeap pregnancy_record > Bitmap Idx pregnancy_record_pkey (**Sort of 3000 rows (order not index supported)**) | 2.25 | Idx pregnancy_page_idx | 0.06 |
| specialties.pregnancy list (keyset) | Sort > Idx pregnancy_patient_idx | 0.22 | Idx pregnancy_page_idx | 0.03 |
| specialties.pregnancy of patient | Sort > Idx pregnancy_patient_idx | 0.05 | Sort > Idx pregnancy_patient_idx | 0.03 |
| specialties.pregnancy by status | Sort > BitmapHeap pregnancy_record > Bitmap Idx pregnancy_record_pkey | 0.97 | Idx pregnancy_status_page_idx | 0.07 |
| specialties.hiv list | Sort > BitmapHeap hiv_program_record > Bitmap Idx hiv_program_record_pkey (**Sort of 3000 rows (order not index supported)**) | 1.69 | Idx hiv_page_idx | 0.07 |
| specialties.hiv list (keyset) | Sort > Idx hiv_patient_idx | 0.19 | Idx hiv_page_idx | 0.04 |
| specialties.hiv of patient | Sort > Idx hiv_patient_idx | 0.05 | Sort > Idx hiv_patient_idx | 0.05 |
| specialties.hiv by status | Sort > BitmapHeap hiv_program_record > Bitmap Idx hiv_program_record_pkey (**Sort of 2700 rows (order not index supported)**) | 2.54 | Idx hiv_page_idx | 0.08 |
| engagement.chat messages of channel | Sort > BitmapHeap chat_message > Bitmap Idx chat_channel_idx | 0.41 | Sort > BitmapHeap chat_message > Bitmap Idx chat_channel_idx | 0.28 |
| engagement.notification templates | Sort > Seq Scan on notification_template | 0.18 | Sort > Seq Scan on notification_template | 0.17 |
| engagement.sms log list | Sort > BitmapHeap sms_log > Bitmap Idx sms_log_pkey (**Sort of 20000 rows (order not index supported)**) | 15.91 | Idx sms_log_page_idx | 0.08 |
| engagement.sms log list (keyset) | Sort > Idx sms_patient_idx | 1.79 | Idx sms_log_page_idx | 0.04 |
| engagement.sms log of patient | Sort > Idx sms_patient_idx | 0.06 | Sort > Idx sms_patient_idx | 0.06 |
| engagement.sms log by status | Sort > BitmapHeap sms_log > Bitmap Idx sms_log_pkey | 6.66 | Sort > BitmapHeap sms_log > Bitmap Idx sms_log_pkey | 10.24 |
| inpatient.admissions list | Sort > BitmapHeap admission > Bitmap Idx admission_pkey (**Sort of 5000 rows (order not index supported)**) | 2.25 | Idx admission_page_idx | 0.05 |
| inpatient.admissions list (keyset) | Sort > Idx admission_status_idx | 0.35 | Idx admission_page_idx | 0.03 |
| inpatient.admissions by status | Sort > BitmapHeap admission > Bitmap Idx admission_active_bed_uq | 0.10 | Sort > BitmapHeap admission > Bitmap Idx admission_active_bed_uq | 0.19 |
| inpatient.admissions of patient | Sort > Idx admission_patient_idx | 0.04 | Sort > Idx admission_patient_idx | 0.03 |
| inpatient.beds list | Idx bed_pkey | 0.10 | Idx bed_pkey | 0.09 |
| inpatient.beds of ward (keyset) | Sort > BitmapHeap bed > Bitmap Idx bed_label_uq | 0.07 | Sort > BitmapHeap bed > Bitmap Idx bed_label_uq | 0.08 |
| inpatient.beds by status | Sort > BitmapHeap bed > Bitmap Idx bed_label_uq | 0.29 | Sort > BitmapHeap bed > Bitmap Idx bed_label_uq | 0.51 |
| inpatient.nursing notes of admission | Incremental Sort > Idx nursing_note_adm_idx | 0.04 | Incremental Sort > Idx nursing_note_adm_idx | 0.04 |
| revenue.tariff prices | Sort > BitmapHeap tariff_price > Bitmap Idx tariff_price_pkey (**Sort of 2000 rows (order not index supported); allow-listed D391**) | 1.18 | Sort > BitmapHeap tariff_price > Bitmap Idx tariff_price_pkey (**Sort of 2000 rows (order not index supported); allow-listed D391**) | 1.47 |
| revenue.tariff prices by category | Sort > BitmapHeap tariff_price > Bitmap Idx tariff_price_pkey | 0.81 | Sort > BitmapHeap tariff_price > Bitmap Idx tariff_price_pkey | 0.63 |
| revenue.journal entries | IdxOnly journal_date_idx | 0.12 | IdxOnly journal_date_idx | 0.09 |
| revenue.journal entries by type | Idx journal_date_idx | 0.08 | Idx journal_date_idx | 0.08 |
| revenue.conventions | Sort > Seq Scan on payer_convention | 0.08 | Sort > Seq Scan on payer_convention | 0.11 |
| revenue.letters of guarantee | Sort > BitmapHeap letter_of_guarantee > Bitmap Idx pec_number_uq (**Sort of 5000 rows (order not index supported); allow-listed D391**) | 2.55 | Sort > BitmapHeap letter_of_guarantee > Bitmap Idx pec_number_uq (**Sort of 5000 rows (order not index supported); allow-listed D391**) | 3.18 |
| revenue.letters of guarantee of patient | Sort > Idx pec_patient_idx | 0.05 | Sort > Idx pec_patient_idx | 0.05 |
| revenue.cashier shifts | Sort > BitmapHeap cashier_shift > Bitmap Idx cashier_shift_pkey (**Sort of 3000 rows (order not index supported); allow-listed D391**) | 2.11 | Sort > BitmapHeap cashier_shift > Bitmap Idx cashier_shift_pkey (**Sort of 3000 rows (order not index supported); allow-listed D391**) | 2.64 |
| revenue.cashier shifts by status | Sort > BitmapHeap cashier_shift > Bitmap Idx cashier_shift_pkey (**Sort of 3000 rows (order not index supported); allow-listed D391**) | 1.82 | Sort > BitmapHeap cashier_shift > Bitmap Idx cashier_shift_pkey (**Sort of 3000 rows (order not index supported); allow-listed D391**) | 2.56 |
| sync_review.pending list | IdxOnly sync_review_queue_status_idx | 0.11 | IdxOnly sync_review_queue_status_idx | 0.11 |
| sync_review.pending list (cursor) | Idx sync_review_queue_pkey > Sort > BitmapHeap sync_review_queue > Bitmap Idx sync_review_queue_status_idx | 0.16 | Idx sync_review_queue_pkey > Sort > BitmapHeap sync_review_queue > Bitmap Idx sync_review_queue_status_idx | 0.09 |
| sync_review.all list | Sort > Seq Scan on sync_review_queue (**Sort of 5000 rows (order not index supported), sync_review_queue (~20000 rows)**) | 7.57 | IdxOnly sync_review_queue_page_idx | 0.09 |
| webhook_subscription.list | Sort > Seq Scan on webhook_subscriptions | 0.16 | Sort > Seq Scan on webhook_subscriptions | 0.06 |
| api_clients.list | Sort > Seq Scan on api_clients | 0.04 | Sort > Seq Scan on api_clients | 0.04 |
| api_keys.of client | Idx api_keys_client_idx | 0.03 | Idx api_keys_client_idx | 0.02 |
| api_usage.daily report (30 days) | Sort > Aggregate > BitmapHeap api_usage_events > Bitmap Idx api_usage_tenant_time_idx (**Sort of 9108 rows (order not index supported); allow-listed D390**) | 16.38 | Sort > Aggregate > BitmapHeap api_usage_events > Bitmap Idx api_usage_tenant_time_idx (**Sort of 9108 rows (order not index supported); allow-listed D390**) | 17.13 |
(Plan abbreviations: `Idx` = Index Scan using, `IdxOnly` = Index Only Scan, `BitmapHeap` = Bitmap Heap Scan.) Absolute times are small because the volume is small
(5,000 rows per tenant); the point is the plan shape: before, the patient directory, keyset lists, stock by name and all outbox cursor reads sorted a whole
tenant (or a 200,000 row table) per page; after, every page is an ordered index range read of about 50 rows, independent of table size.

## Index list (all additive, `CREATE INDEX IF NOT EXISTS`, tenant_id first, in the module's own Flyway folder)
| migration | index | serves |
|---|---|---|
| patient_access V18190 | `patient_directory_page_idx (tenant_id, registered_at DESC, id DESC) WHERE archived_at IS NULL`; `patient_directory_page_all_idx` (same, includeArchived) | patient directory page, keyset, text search ordering |
| outpatient_clinical V3390 | `preconsult_waiting_page_idx (tenant_id, created_at DESC, id DESC) WHERE status='waiting'` | preconsult queue |
| | `encounter_patient_page_idx (tenant_id, patient_id, created_at DESC, id DESC)` | encounters of a patient (old index ended in encounter_date, the order is created_at) |
| | `follow_up_page_idx`, `follow_up_status_page_idx (tenant_id, [status,] created_at DESC, id DESC)` | follow-up lists |
| diagnostics V5290 | `lab_order_page_idx`, `lab_order_status_page_idx`, `lab_order_patient_page_idx` (`..., requested_at DESC, id DESC`) | lab orders by status / patient / all |
| orders_medication V4290 | `stock_lot_fefo_page_idx (tenant_id, expiry_date, id)`; `stock_lot_name_page_idx (tenant_id, lower(name), id)` | stock lots FEFO and by name |
| revenue_cycle V10490 | `invoice_page_idx`, `invoice_status_page_idx`, `invoice_patient_page_idx` (`..., issued_at DESC, id DESC`); `payment_page_idx (tenant_id, paid_at DESC, id DESC)` | invoices by patient/status/all, payments |
| platform V1790 | `outbox_tenant_feed_idx (tenant_id, occurred_at, event_id)`; `outbox_tenant_type_feed_idx (tenant_id, event_type, occurred_at, event_id)`; `outbox_tenant_unpublished_idx (tenant_id, occurred_at) WHERE published_at IS NULL` | webhook feed, event-type readers, relay |
| | `webhook_deliveries_due_page_idx (tenant_id, next_attempt_at, id) WHERE status IN ('pending','retrying')` | webhook pick-up |
| platform V1791 (D390) | `sync_review_queue_page_idx (tenant_id, created_at, review_id)` | sync review list without status filter (tenant from RLS) |
| workforce V12290 (D390) | `payslip_page_idx (tenant_id, generated_at DESC, id DESC)` | payslip list, keyset, status filter |
| hospital_operations V11190 (D390) | `resource_page_idx (tenant_id, created_at DESC, id DESC)`; `booking_page_idx (tenant_id, start_time, id)` | resource list; booking list / keyset (ascending) |
| specialties V7190 (D390) | `pregnancy_page_idx`, `hiv_page_idx (tenant_id, enrolled_at DESC, id DESC)`; `pregnancy_status_page_idx`, `hiv_status_page_idx (tenant_id, status, enrolled_at DESC, id DESC)` | programme lists, keyset, by status |
| patient_engagement V9190 (D390) | `sms_log_page_idx (tenant_id, created_at DESC, id DESC)` | SMS log list / keyset |
| inpatient_acute V6190 (D390) | `admission_page_idx (tenant_id, admitted_at DESC, id DESC)` | admissions list / keyset |

Already well indexed (no change): sync pull `(tenant_id, server_seq)`, audit `UNIQUE (tenant_id, chain, seq)` (page, scan/verify, by actor with seq cursor) and
`(tenant_id, entity_id)`, idempotency PK `(tenant_id, idempotency_key)`, patient phone / national id / clinic number, role assignment events `(tenant_id, subject_id, role_key, seq)`,
membership unique `subject_id`. Version numbers were chosen above each module's current highest so Flyway never sees an "out of order" migration on an already migrated database.

## Keyset pagination review
Every cursor endpoint orders by `(timestamp-or-key DESC, id DESC)` with a row-value comparison (`(created_at, id) < (?, ?)`), or by one monotonic key
(`audit.seq`, `stock_movement.id`, `server_seq`); each now has a matching index (the test fails otherwise). Two noted, unchanged items:
1. `outbox_events` cursors compare `event_id::text` while ordering by the uuid `event_id` (JdbcOutboxReader.after, used by the dispense feed, and
   JdbcWebhookRepository.eventsAfter, the webhook fan-out). **Resolved without a code change (D392):** PostgreSQL prints a uuid as 32 lowercase hex digits with
   hyphens at fixed positions, and `0-9` sort before `a-f` in byte order and in the usual linguistic collations, so the text order and the uuid byte order are identical; no row can be skipped or
   repeated. `OutboxCursorPagingTest` pins it: 69 events on 3 shared timestamps (ids crafted around digit/letter and group boundaries plus random ones) are paged
   with limits 1 to 7 through both readers and come back exactly once, in order; a property check over 5,000+ ids shows uuid order = text order under the default,
   `C` and `POSIX` collations. The cursor was NOT changed to a uuid comparison: the webhook cursor row starts with `last_event_id = ''` (not a uuid) and dispense
   consumers hold opaque `(occurred_at, event_id)` positions; `?::uuid` would reject the former, and `ORDER BY event_id::text` would lose the index order.
2. Status-filtered lists (`lab_order`, `invoice`, `follow_up` by status) may still be planned as Bitmap + top-N sort on the older status index when the status is common;
   the cost is bounded by that tenant's rows with that status (about 200 to 450 buffers here), and the new `*_status_page_idx` indexes take over as data grows.
3. Pass 6O: `engagement.sms log by status`, `workforce.shifts of user / in window` and `hospital_ops.bookings in window` are planned as Bitmap + top-N sort of one
   tenant's matching rows (200 to 1,000 rows here, 2 to 10 ms); within the limit, no new index (status/user/window variants would multiply indexes for small gains).
4. The unpublished-outbox relay still picks the old `outbox_unpublished_idx` (208 buffers); the new tenant-first partial index is there for when more tenants share the table.

## Owed to the revenue_cycle owner (D391)
`src/main/resources/db/migration/revenue_cycle` is owned by another work stream, so these lists are measured and **allow-listed** in `DbPerformanceTest.ALLOWED_GAPS`
instead of indexed. Each sorts all of a tenant's rows per page today. Suggested additive indexes (new `V<n>__perf_*.sql` above V10490 in that folder):

| query (repository) | gap | suggested index |
|---|---|---|
| revenue.tariff prices (JdbcTariffRepository.tariffs) | Sort of 2,000 rows | `(tenant_id, last_modified_at DESC, id DESC)` on `tariff_price` (the category filter then also uses it) |
| revenue.letters of guarantee (JdbcCashRepository.letters) | Sort of 5,000 rows | `(tenant_id, created_at DESC, id DESC)` on `letter_of_guarantee` |
| revenue.cashier shifts, by status (JdbcCashRepository.shifts) | Sort of 3,000 rows | `(tenant_id, opened_at DESC, id DESC)` and `(tenant_id, status, opened_at DESC, id DESC)` on `cashier_shift` |

Journal entries (`journal_date_idx`), letters of a patient, tariffs by category and conventions (50 rows) already pass. When the indexes land, delete the entries from
`ALLOWED_GAPS` (the test reports allow-list entries that are no longer needed).

The one D390 entry, `api_usage.daily report (30 days)`, is an aggregate report, not a page: it groups a tenant's usage events of a window capped at 92 days (read through
`api_usage_tenant_time_idx`) and sorts the resulting (day, key, product) groups (about 9,000 here, 16 ms). No b-tree index removes that sort.

## Patient name search (bounded, no trigram added)
`lower(full_name) like '%x%' or ...` (7 columns, case-insensitive substring) cannot use a b-tree index. It is **bounded**: tenant_id is the first column of the page index and the
query stops after 51 rows, so it reads at most one tenant's patients (5,000 here; plan above: index scan in directory order, 0.3 ms, 29 buffers). `pg_trgm` IS shipped in the embedded Postgres,
but is **not added**: a useful trigram plan needs 7 GIN indexes (one per OR branch expression), `CREATE EXTENSION` needs privileges a managed PostgreSQL may withhold from the
migration role (same class of problem as the CREATEROLE note in docs/GO_LIVE_RUNBOOK.md), and the trial volume does not need it. Recipe if a tenant ever exceeds roughly 100,000 patients:
`CREATE EXTENSION pg_trgm;` then `CREATE INDEX CONCURRENTLY ... USING gin (lower(full_name) gin_trgm_ops)` per branch (full_name, clinic_number, id, village, phone and the two coalesce expressions), behind a feature check.
Exact lookups (phone, clinic number, national id) are index equality reads.

## RLS policy expression cost
Policy: `tenant_id = platform.current_tenant_id()`; the function is `LANGUAGE sql STABLE` = `NULLIF(current_setting('app.tenant_id', true), '')`. Postgres inlines it, evaluates it
once per scan (stable expression) and uses it as an **Index Cond** on the tenant-first indexes, not per row. `DbPerformanceTest.rlsTenantPredicateIs...` pins both facts (STABLE, and the
RLS-only `where phone = ?` read shows `tenant_id` in the Index Cond). No change was needed.

## Not changed / limits
No query text or semantics were changed; no existing migration was edited. Roles, permissions, tenants and memberships are tiny and fine as seq scans (assertion limit 1,000 rows); the
per-request membership lookup is a unique index on `subject_id`. Since D390 the remaining modules (workforce, hospital_operations, public_health, research, specialties, engagement, inpatient,
revenue tariff/cash/ledger lists, sync review, webhook subscriptions, API clients/keys/usage) are in the guard (`moreHotQueries()`). Not added: the research
`ledgerOfAgreement` read (unbounded, only used by the one-off migration import check) and the ward list
(20 wards per tenant). Small catalogue lists (pipelines, templates, conventions, webhook subscriptions, API clients) are measured and stay far below the limit.
