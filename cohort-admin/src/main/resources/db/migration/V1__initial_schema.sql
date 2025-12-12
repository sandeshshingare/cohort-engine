-- Cohort definitions table
CREATE TABLE cohorts (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name            VARCHAR(64) NOT NULL UNIQUE,
    description     TEXT,
    rule            JSONB NOT NULL,
    ttl_seconds     INTEGER,
    status          VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      VARCHAR(255) NOT NULL
);

-- Indexes for common queries
CREATE INDEX idx_cohorts_status ON cohorts(status);
CREATE INDEX idx_cohorts_name ON cohorts(name);
CREATE INDEX idx_cohorts_created_at ON cohorts(created_at DESC);

-- Job deployments table
CREATE TABLE job_deployments (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    cohort_id       UUID NOT NULL REFERENCES cohorts(id) ON DELETE CASCADE,
    flink_job_id    VARCHAR(64),
    savepoint_path  TEXT,
    status          VARCHAR(32) NOT NULL,
    error_message   TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Indexes for job deployments
CREATE INDEX idx_job_deployments_cohort_id ON job_deployments(cohort_id);
CREATE INDEX idx_job_deployments_status ON job_deployments(status);
CREATE INDEX idx_job_deployments_created_at ON job_deployments(cohort_id, created_at DESC);

-- Comments
COMMENT ON TABLE cohorts IS 'Cohort definitions with behavioral rules';
COMMENT ON TABLE job_deployments IS 'Flink job deployment history and state';
COMMENT ON COLUMN cohorts.rule IS 'JSON rule definition (Window, EventGroups, Conditions)';
COMMENT ON COLUMN cohorts.ttl_seconds IS 'Membership TTL in seconds; NULL means permanent';

