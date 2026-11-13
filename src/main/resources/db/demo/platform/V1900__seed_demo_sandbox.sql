-- DEMO / TRAINING DATA ONLY. Loaded exclusively when the `demo` profile adds the
-- db/demo/platform Flyway location. Never part of a production migration run.
-- All names are neutral; legacy FAC-DLA-01 / FAC-YDE-02 / FAC-BAM-03 / mobile unit
-- values from the old code are demo data mapped here.

SELECT set_config('app.tenant_id', 'ten_opes_demo_sandbox', true);

INSERT INTO platform.tenants (tenant_id, display_name, is_demo, ai_enabled)
VALUES ('ten_opes_demo_sandbox', 'OPES Demo Sandbox (synthetic data)', true, false);

INSERT INTO platform.facilities (tenant_id, facility_id, display_name, facility_level) VALUES
  ('ten_opes_demo_sandbox', 'fac_demo_site_01',   'Demo District Hospital Alpha',  'District Hospital'),
  ('ten_opes_demo_sandbox', 'fac_demo_site_02',   'Demo Medical Centre Beta',      'CMA'),
  ('ten_opes_demo_sandbox', 'fac_demo_site_03',   'Demo Regional Polyclinic Gamma','District Hospital'),
  ('ten_opes_demo_sandbox', 'fac_demo_mobile_04', 'Demo Mobile Clinic Unit Delta', 'MobileVan');
