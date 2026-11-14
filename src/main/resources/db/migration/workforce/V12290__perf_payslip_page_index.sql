-- Pass 6O (D390): additive keyset index for the payslip list (JdbcWorkforceRepository.payslips: order by generated_at desc, id desc).
-- Measured by DbPerformanceTest; before it, every page sorted all of a tenant's payslips.
CREATE INDEX IF NOT EXISTS payslip_page_idx ON workforce.payslip (tenant_id, generated_at DESC, id DESC);
