ALTER TABLE reconstruction_job ADD COLUMN repair_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE reconstruction_job ADD COLUMN max_repair_classes INTEGER NOT NULL DEFAULT 0;
-- audit rows are not linked to the job row: they must survive deleting the job
CREATE TABLE audit_event (
    id UUID PRIMARY KEY, owner_id VARCHAR(64) NOT NULL, job_public_id VARCHAR(32), event VARCHAR(32) NOT NULL,
    detail TEXT, created_at TIMESTAMPTZ NOT NULL);
CREATE INDEX ix_audit_owner_created ON audit_event (owner_id, created_at DESC);
CREATE INDEX ix_audit_job ON audit_event (job_public_id);
