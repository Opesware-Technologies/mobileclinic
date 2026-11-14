-- Pass 6O (D390): additive keyset indexes for the programme lists (JdbcSpecialtiesRepository: order by enrolled_at desc, id desc, optional status filter).
CREATE INDEX IF NOT EXISTS pregnancy_page_idx ON specialties.pregnancy_record (tenant_id, enrolled_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS pregnancy_status_page_idx ON specialties.pregnancy_record (tenant_id, status, enrolled_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS hiv_page_idx ON specialties.hiv_program_record (tenant_id, enrolled_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS hiv_status_page_idx ON specialties.hiv_program_record (tenant_id, status, enrolled_at DESC, id DESC);
