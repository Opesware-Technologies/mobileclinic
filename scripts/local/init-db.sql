-- LOCAL DEVELOPMENT ONLY (mounted by docker-compose.local.yml). Synthetic credentials; never reuse.
-- The container's POSTGRES_USER (opes_owner_local) is a superuser of this throw-away database, which keeps the local migration simple.
-- In production the migration role is NOT a superuser: see docs/GO_LIVE_RUNBOOK.md section 3 for the exact privileges it needs
-- (CREATE ROLE / ADMIN OPTION on opes_app and opes_tenant_lister so that migration V1004 can GRANT and ALTER FUNCTION OWNER).
CREATE ROLE opes_app_login_local LOGIN PASSWORD 'local-synthetic-app-pw' NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
