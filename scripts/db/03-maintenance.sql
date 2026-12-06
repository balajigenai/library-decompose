-- Maintenance. Review each statement before running; these change data.

-- Requeue one stuck job (worker died and recovery has not picked it up yet)
-- UPDATE reconstruction_job SET job_status = 'QUEUED', current_stage = 'QUEUED' WHERE job_id = 'JOB-1001' AND job_status NOT IN ('COMPLETED','PARTIAL_SUCCESS','FAILED','CANCELLED');
-- DELETE FROM worker_lease WHERE job_id = (SELECT id FROM reconstruction_job WHERE job_id = 'JOB-1001');

-- Delete finished jobs older than 30 days (child rows cascade). Job files on disk are removed separately by the worker cleanup.
-- DELETE FROM reconstruction_job WHERE completed_at < now() - interval '30 days';
