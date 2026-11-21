-- Validates the widened category CHECK added NOT VALID in V60701 (every existing row already satisfies it: the old set is a subset).
ALTER TABLE platform.cp_tenant_profiles VALIDATE CONSTRAINT cp_tenant_profiles_category_check;
