CREATE SEQUENCE job_public_seq START 1001;
CREATE TABLE reconstruction_job (
    id UUID PRIMARY KEY, job_id VARCHAR(32) NOT NULL UNIQUE, owner_id VARCHAR(64) NOT NULL,
    idempotency_key VARCHAR(128), original_filename VARCHAR(255) NOT NULL, original_file_path VARCHAR(1024) NOT NULL,
    file_checksum VARCHAR(64) NOT NULL, file_size BIGINT NOT NULL, jar_type VARCHAR(32), java_version VARCHAR(16),
    decompiler_engine VARCHAR(64), job_status VARCHAR(32) NOT NULL, current_stage VARCHAR(64),
    progress_percentage INTEGER NOT NULL DEFAULT 0, total_classes INTEGER NOT NULL DEFAULT 0,
    processed_classes INTEGER NOT NULL DEFAULT 0, decompiler_strategy VARCHAR(16) NOT NULL, build_tool VARCHAR(16) NOT NULL,
    validation_enabled BOOLEAN NOT NULL, fallback_enabled BOOLEAN NOT NULL, include_nested_jars BOOLEAN NOT NULL,
    license_basis VARCHAR(64), approval_reference VARCHAR(255), attempt_count INTEGER NOT NULL DEFAULT 0,
    cancel_requested BOOLEAN NOT NULL DEFAULT FALSE, created_at TIMESTAMPTZ NOT NULL, started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ, error_message TEXT);
CREATE UNIQUE INDEX ux_job_owner_idem ON reconstruction_job (owner_id, idempotency_key) WHERE idempotency_key IS NOT NULL;
CREATE INDEX ix_job_status_created ON reconstruction_job (job_status, created_at);
CREATE TABLE jar_class_inventory (
    id UUID PRIMARY KEY, job_id UUID NOT NULL REFERENCES reconstruction_job(id) ON DELETE CASCADE,
    class_name VARCHAR(512) NOT NULL, package_name VARCHAR(512), class_file_path TEXT, class_version INTEGER,
    decompilation_status VARCHAR(32), selected_engine VARCHAR(32), generated_source_path TEXT, compilation_status VARCHAR(32));
CREATE INDEX ix_class_job ON jar_class_inventory (job_id);
CREATE TABLE dependency_inventory (
    id UUID PRIMARY KEY, job_id UUID NOT NULL REFERENCES reconstruction_job(id) ON DELETE CASCADE,
    group_id VARCHAR(255), artifact_id VARCHAR(255), version VARCHAR(128), dependency_type VARCHAR(16),
    identification_method VARCHAR(64), confidence_level VARCHAR(16), resolution_status VARCHAR(32), evidence TEXT);
CREATE INDEX ix_dep_job ON dependency_inventory (job_id);
CREATE TABLE processing_stage (
    id UUID PRIMARY KEY, job_id UUID NOT NULL REFERENCES reconstruction_job(id) ON DELETE CASCADE,
    stage_name VARCHAR(64) NOT NULL, stage_status VARCHAR(16) NOT NULL, start_time TIMESTAMPTZ NOT NULL,
    end_time TIMESTAMPTZ, attempt_number INTEGER NOT NULL, error_details TEXT);
CREATE INDEX ix_stage_job ON processing_stage (job_id);
CREATE TABLE validation_report (
    id UUID PRIMARY KEY, job_id UUID NOT NULL REFERENCES reconstruction_job(id) ON DELETE CASCADE,
    build_status VARCHAR(32) NOT NULL, total_source_files INTEGER NOT NULL, compiled_source_files INTEGER NOT NULL,
    failed_source_files INTEGER NOT NULL, report_path TEXT, created_at TIMESTAMPTZ NOT NULL);
CREATE INDEX ix_validation_job ON validation_report (job_id);
CREATE TABLE worker_lease (
    id UUID PRIMARY KEY, job_id UUID NOT NULL UNIQUE REFERENCES reconstruction_job(id) ON DELETE CASCADE,
    worker_id VARCHAR(128) NOT NULL, lease_expires_at TIMESTAMPTZ NOT NULL, heartbeat_at TIMESTAMPTZ NOT NULL,
    claimed_at TIMESTAMPTZ NOT NULL);
