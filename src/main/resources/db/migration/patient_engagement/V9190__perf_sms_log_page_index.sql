-- Pass 6O (D390): additive keyset index for the SMS log list (JdbcEngagementRepository.logs: order by created_at desc, id desc).
CREATE INDEX IF NOT EXISTS sms_log_page_idx ON patient_engagement.sms_log (tenant_id, created_at DESC, id DESC);
