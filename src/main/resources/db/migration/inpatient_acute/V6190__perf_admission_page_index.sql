-- Pass 6O (D390): additive keyset index for the admissions list (JdbcInpatientRepository.admissions: order by admitted_at desc, id desc).
CREATE INDEX IF NOT EXISTS admission_page_idx ON inpatient_acute.admission (tenant_id, admitted_at DESC, id DESC);
