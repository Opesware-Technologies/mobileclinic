-- Pass 6O (D390): additive index for the unfiltered sync review list (SyncReviewService.list: order by created_at, review_id; the tenant comes from RLS).
CREATE INDEX IF NOT EXISTS sync_review_queue_page_idx ON platform.sync_review_queue (tenant_id, created_at, review_id);
