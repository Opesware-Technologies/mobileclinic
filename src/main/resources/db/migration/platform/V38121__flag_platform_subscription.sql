-- Registers the per-tenant flag api.platform_subscription (default OFF; an absent row = OFF). Only INSERTS the module when it is missing from platform.cp_flag_modules(), so it
-- composes with every other flag migration (the list stays the union). The Java list (ApiModules.ALL) gets the same module appended.
DO $$
DECLARE cur text[] := platform.cp_flag_modules();
BEGIN
    IF NOT ('platform_subscription' = ANY (cur)) THEN
        cur := cur || ARRAY['platform_subscription'];
        EXECUTE format('CREATE OR REPLACE FUNCTION platform.cp_flag_modules() RETURNS text[] LANGUAGE sql IMMUTABLE SET search_path = pg_catalog AS $f$ SELECT %L::text[] $f$', cur::text);
    END IF;
END
$$;
