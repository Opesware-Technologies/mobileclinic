-- S-09 (mobile audit wave): sensitive patient READS from the mobile apps and the portal are written to the existing append-only sensitive_read_log
-- (category 'patient_read'). Extra columns, ids/tokens only, never PHI: the channel (mobile|web|api), the device id and app version the client sent,
-- a purpose token (care, self, guardian, caregiver) and, for searches, the number of rows returned (the query itself is stored only as a hash in record_id).
ALTER TABLE platform.sensitive_read_log
    ADD COLUMN channel      varchar(20),
    ADD COLUMN device_id    varchar(120),
    ADD COLUMN app_version  varchar(40),
    ADD COLUMN purpose      varchar(40),
    ADD COLUMN result_count integer CHECK (result_count IS NULL OR result_count >= 0);
