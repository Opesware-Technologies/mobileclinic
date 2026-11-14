-- DEMO / TRAINING DATA ONLY (db/demo/platform location, never a production migration). Switches on the API modules the sandbox seeder and the
-- developer documentation use, for the synthetic sandbox tenant only. Every other tenant keeps all flags OFF.
SELECT set_config('app.tenant_id', 'ten_opes_demo_sandbox', true);

INSERT INTO platform.tenant_feature_flags (tenant_id, flag, enabled) VALUES
  ('ten_opes_demo_sandbox', 'api.patient_access', true),
  ('ten_opes_demo_sandbox', 'api.hospital_operations', true),
  ('ten_opes_demo_sandbox', 'api.webhooks', true);
