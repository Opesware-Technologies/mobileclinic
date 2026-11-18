-- Module 81: V38210 created the ingest-key and dead-letter tables with row level security but no grants, so the application role could not touch them
-- (permission denied => 500 on POST /pharmacy-dispensations/ingest). Keys are insert-only; dead letters may change status (replayed / discarded).
GRANT SELECT, INSERT ON research_ctms.pharmacy_ingest_key TO opes_app;
GRANT SELECT, INSERT, UPDATE ON research_ctms.pharmacy_ingest_dead_letter TO opes_app;
