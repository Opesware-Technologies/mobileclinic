-- Pass 6O (D390): additive keyset indexes (JdbcOperationsRepository.resources: created_at desc, id desc; bookings: start_time asc, id asc).
CREATE INDEX IF NOT EXISTS resource_page_idx ON hospital_operations.resource (tenant_id, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS booking_page_idx ON hospital_operations.booking (tenant_id, start_time, id);
