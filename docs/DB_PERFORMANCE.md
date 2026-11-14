# Database performance and index review (D300-D303)

Scope: 3-month, 4-clinic trial. Data is small, but the design must not collapse when it grows. Everything below was measured with
`src/test/java/com/opeshealth/platform/DbPerformanceTest.java` on embedded PostgreSQL (Zonky, PG 16), **as the NOBYPASSRLS app role `opes_app`
with `app.tenant_id` bound**, so the RLS predicate is part of every plan. Data is synthetic (`generate_series`), nothing real.

## Synthetic volume (4 tenants)
20,000 patients (5,000 each, 2% archived, 10% organisation-wide), 20,000 preconsults (2% waiting), 50,000 encounters, 10,000 follow-ups (5% pending),
20,000 lab orders (4% pending), 8,000 stock lots, 20,000 stock movements, 20,000 invoices (10% unpaid), **200,000 outbox rows** (2% unpublished),
**100,000 sync rows**, **100,000 audit entries**, 20,000 idempotency keys, 20,000 webhook deliveries (1% due), 200 user memberships, 40 roles.
Queries run with a facility scope clause (`facility_id is null or facility_id in (?)`) exactly as the repositories build them.

## How the guard works
`DbPerformanceTest` runs `EXPLAIN (ANALYZE, BUFFERS, VERBOSE, FORMAT JSON)` (second, warm run) for 37 hot queries copied from the Jdbc repositories and FAILS if
- a query reads a table with more than 1,000 estimated rows with a **Seq Scan**, or
- a query does a full **Sort** of more than 1,000 input rows (the ORDER BY or keyset order is not index supported).

It also asserts `platform.current_tenant_id()` is `STABLE` and that a tenant-scoped read without any explicit tenant predicate still gets the RLS tenant
condition as an index condition. The report is written to `target/db-performance-report.md`; `-Dopes.perf.before=true` leaves the `__perf_` migrations out and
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

Already well indexed (no change): sync pull `(tenant_id, server_seq)`, audit `UNIQUE (tenant_id, chain, seq)` (page, scan/verify, by actor with seq cursor) and
`(tenant_id, entity_id)`, idempotency PK `(tenant_id, idempotency_key)`, patient phone / national id / clinic number, role assignment events `(tenant_id, subject_id, role_key, seq)`,
membership unique `subject_id`. Version numbers were chosen above each module's current highest so Flyway never sees an "out of order" migration on an already migrated database.

## Keyset pagination review
Every cursor endpoint orders by `(timestamp-or-key DESC, id DESC)` with a row-value comparison (`(created_at, id) < (?, ?)`), or by one monotonic key
(`audit.seq`, `stock_movement.id`, `server_seq`); each now has a matching index (the test fails otherwise). Two noted, unchanged items:
1. `outbox_events` cursors compare `event_id::text` while ordering by the uuid `event_id`. The order is index supported (Incremental Sort on the tied `occurred_at` prefix, cheap),
   but text and uuid orders differ, so rows with an identical `occurred_at` could be skipped by a text cursor. Semantics were not changed; owner/backend item.
2. Status-filtered lists (`lab_order`, `invoice`, `follow_up` by status) may still be planned as Bitmap + top-N sort on the older status index when the status is common;
   the cost is bounded by that tenant's rows with that status (about 200 to 450 buffers here), and the new `*_status_page_idx` indexes take over as data grows.
3. The unpublished-outbox relay still picks the old `outbox_unpublished_idx` (208 buffers); the new tenant-first partial index is there for when more tenants share the table.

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
per-request membership lookup is a unique index on `subject_id`. Queries in modules not listed above (workforce, hospital_operations, public_health, research, specialties, engagement, inpatient,
tariff/cash/ledger lists) follow the same `(tenant_id, ts DESC, id DESC)` shape but are NOT yet in the guard and were not measured: add them to `hotQueries()` when their flags go live.
