-- Read-only queries for looking at the system.  psql -U jarrecon -d jarrecon -f scripts/db/02-inspect.sql

-- Jobs by status
SELECT job_status, count(*) FROM reconstruction_job GROUP BY job_status ORDER BY 2 DESC;

-- Latest 20 jobs
SELECT job_id, owner_id, original_filename, job_status, current_stage, progress_percentage, attempt_count, created_at, completed_at
FROM reconstruction_job ORDER BY created_at DESC LIMIT 20;

-- Running jobs and who holds them (a stale heartbeat means a lost worker)
SELECT j.job_id, j.job_status, l.worker_id, l.heartbeat_at, l.lease_expires_at,
       l.lease_expires_at < now() AS lease_expired
FROM worker_lease l JOIN reconstruction_job j ON j.id = l.job_id ORDER BY l.heartbeat_at;

-- Queue depth and oldest waiting job
SELECT count(*) AS queued, min(created_at) AS oldest FROM reconstruction_job WHERE job_status = 'QUEUED';

-- Failed jobs with reasons
SELECT job_id, original_filename, error_message, completed_at FROM reconstruction_job
WHERE job_status = 'FAILED' ORDER BY completed_at DESC LIMIT 20;

-- Stage timings for one job (replace JOB-1001)
SELECT s.stage_name, s.stage_status, s.attempt_number, s.end_time - s.start_time AS duration, s.error_details
FROM processing_stage s JOIN reconstruction_job j ON j.id = s.job_id WHERE j.job_id = 'JOB-1001' ORDER BY s.start_time;

-- Decompilation outcome per job
SELECT j.job_id, c.decompilation_status, c.selected_engine, count(*)
FROM jar_class_inventory c JOIN reconstruction_job j ON j.id = c.job_id
GROUP BY j.job_id, c.decompilation_status, c.selected_engine ORDER BY j.job_id;

-- Dependencies needing attention
SELECT j.job_id, d.group_id, d.artifact_id, d.version, d.confidence_level, d.resolution_status
FROM dependency_inventory d JOIN reconstruction_job j ON j.id = d.job_id
WHERE d.dependency_type <> 'JDK' AND d.resolution_status NOT IN ('RESOLVED', 'BUNDLED')
ORDER BY j.job_id, d.confidence_level;

-- Validation summary
SELECT j.job_id, v.build_status, v.total_source_files, v.compiled_source_files, v.failed_source_files
FROM validation_report v JOIN reconstruction_job j ON j.id = v.job_id ORDER BY v.created_at DESC LIMIT 20;
