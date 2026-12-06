-- Supports GET /api/v1/jobs (a user's jobs, newest first).
CREATE INDEX ix_job_owner_created ON reconstruction_job (owner_id, created_at DESC);
