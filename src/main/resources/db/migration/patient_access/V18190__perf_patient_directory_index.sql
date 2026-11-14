-- D300 (9B DB performance): the patient directory page orders by (registered_at DESC, id DESC) within a tenant (keyset cursor); no existing index matched
-- that order, so every page sorted the whole tenant. The partial index serves the default list (archived patients excluded); the full one serves includeArchived.
-- Additive, query semantics unchanged. (Highest existing patient_access version is V18000, so this one is numbered after it.)
CREATE INDEX IF NOT EXISTS patient_directory_page_idx ON patient_access.patient (tenant_id, registered_at DESC, id DESC) WHERE archived_at IS NULL;
CREATE INDEX IF NOT EXISTS patient_directory_page_all_idx ON patient_access.patient (tenant_id, registered_at DESC, id DESC);
