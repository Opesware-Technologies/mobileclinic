-- Removes the SYNTHETIC clinical dataset written by ClinicalJourneySeeder (markers clinical-seed:v1:*) from ONE tenant.
-- Run as the database OWNER after a backup (RLS must be bypassed to reach every module's rows):
--   docker compose --env-file .env exec -T db psql -U "$OPES_DB_OWNER_USER" -d "$OPES_DB_NAME" -v tenant=test-clinic-01 -f - < ../../scripts/seed/remove-clinical-seed.sql
-- Dry run by default (ROLLBACK, NOTICE counts only); add -v apply=1 to COMMIT.
-- Scope: rows whose id, or any *_id column, equals an id recorded under a clinical-seed:v1 marker of that tenant (patients, encounters,
-- orders, admissions, invoices, stock lots, wards, beds, references, ...), plus the seeded catalogue/tariff codes (LAB-, IMG-, DRG-, SRV-,
-- BED-GENERAL, BED-PAED). Append-only trails (outbox, audit, change history) that refuse deletion are kept and listed: they record that
-- the synthetic data existed. Queue service points, visit types and the clinical gates the run switched on are left as clinic settings.
\set ON_ERROR_STOP 1
\if :{?apply}
\else
\set apply 0
\endif
SELECT set_config('seed.tenant', :'tenant', false), set_config('seed.apply', :'apply', false);
BEGIN;
DO $$
DECLARE
  t   text := current_setting('seed.tenant');
  ids text[];
  r   record;
  n   bigint;
  pass int;
  left_over int;
BEGIN
  SELECT array_agg(DISTINCT response_body ->> 'id') INTO ids
  FROM platform.idempotency_keys
  WHERE tenant_id = t AND idempotency_key LIKE 'clinical-seed:v1:%' AND response_body ->> 'id' IS NOT NULL;
  IF ids IS NULL THEN RAISE NOTICE 'no clinical-seed:v1 markers for tenant %', t; RETURN; END IF;
  RAISE NOTICE 'seeded ids recorded: %', array_length(ids, 1);
  FOR pass IN 1..8 LOOP
    left_over := 0;
    FOR r IN
      SELECT c.table_schema s, c.table_name tb, c.column_name col
      FROM information_schema.columns c
      JOIN information_schema.tables x ON x.table_schema = c.table_schema AND x.table_name = c.table_name AND x.table_type = 'BASE TABLE'
      WHERE c.table_schema NOT IN ('pg_catalog', 'information_schema', 'public')
        AND (c.column_name = 'id' OR (c.column_name LIKE '%\_id' AND c.column_name NOT IN ('tenant_id', 'facility_id')))
        AND c.data_type IN ('character varying', 'text', 'uuid')
        AND EXISTS (SELECT 1 FROM information_schema.columns y WHERE y.table_schema = c.table_schema AND y.table_name = c.table_name AND y.column_name = 'tenant_id')
        AND NOT (c.table_schema = 'platform' AND c.table_name IN ('tenants', 'facilities', 'user_memberships', 'idempotency_keys'))
    LOOP
      BEGIN
        EXECUTE format('DELETE FROM %I.%I WHERE tenant_id = $1 AND %I::text = ANY($2)', r.s, r.tb, r.col) USING t, ids;
        GET DIAGNOSTICS n = ROW_COUNT;
        IF n > 0 THEN RAISE NOTICE 'pass % %.%(%): % rows', pass, r.s, r.tb, r.col, n; END IF;
      EXCEPTION WHEN OTHERS THEN
        left_over := left_over + 1;
        IF pass = 8 THEN RAISE NOTICE 'kept %.%(%): %', r.s, r.tb, r.col, SQLERRM; END IF;
      END;
    END LOOP;
    EXIT WHEN left_over = 0;
  END LOOP;
  FOR r IN SELECT * FROM (VALUES ('revenue_cycle', 'catalogue_item', 'code'), ('revenue_cycle', 'tariff_price', 'tariff_code')) v(s, tb, col) LOOP
    BEGIN
      EXECUTE format($q$DELETE FROM %I.%I WHERE tenant_id = $1 AND (%I ~ '^(LAB|IMG|DRG|SRV)-' OR %I IN ('BED-GENERAL', 'BED-PAED'))$q$, r.s, r.tb, r.col, r.col) USING t;
      GET DIAGNOSTICS n = ROW_COUNT;
      RAISE NOTICE '%.%: % seeded catalogue rows', r.s, r.tb, n;
    EXCEPTION WHEN OTHERS THEN RAISE NOTICE 'kept %.%: %', r.s, r.tb, SQLERRM;
    END;
  END LOOP;
  DELETE FROM platform.idempotency_keys WHERE tenant_id = t AND idempotency_key LIKE 'clinical-seed:v1:%';
  GET DIAGNOSTICS n = ROW_COUNT;
  RAISE NOTICE 'markers removed: %', n;
END $$;
SELECT CASE WHEN current_setting('seed.apply') = '1' THEN 'COMMIT' ELSE 'ROLLBACK (dry run; pass -v apply=1)' END AS outcome \gset
\if :apply
COMMIT;
\else
ROLLBACK;
\endif
\echo :outcome
