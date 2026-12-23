ALTER TABLE curation.memory_run DROP CONSTRAINT memory_run_status_check;
ALTER TABLE curation.memory_run DROP CONSTRAINT memory_run_learning_status_check;
ALTER TABLE curation.memory_run DROP CONSTRAINT memory_run_maintenance_status_check;
ALTER TABLE curation.memory_run ADD CONSTRAINT memory_run_status_check
    CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED', 'SKIPPED'));
ALTER TABLE curation.memory_run ADD CONSTRAINT memory_run_learning_status_check
    CHECK (learning_status IN ('SUCCEEDED', 'FAILED', 'SKIPPED'));
ALTER TABLE curation.memory_run ADD CONSTRAINT memory_run_maintenance_status_check
    CHECK (maintenance_status IN ('SUCCEEDED', 'FAILED', 'SKIPPED'));
