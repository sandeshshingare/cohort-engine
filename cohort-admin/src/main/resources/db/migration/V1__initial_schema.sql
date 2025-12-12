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

-- ========================================
-- Indexes for Cohorts Table
-- ========================================

-- Basic query indexes
CREATE INDEX idx_cohorts_status ON cohorts(status);
CREATE INDEX idx_cohorts_name ON cohorts(name);
CREATE INDEX idx_cohorts_created_at ON cohorts(created_at DESC);
CREATE INDEX idx_cohorts_created_by ON cohorts(created_by);

-- Composite index for cleanup job (finds stuck cohorts in DEPLOYING state)
CREATE INDEX idx_cohorts_status_created_at 
    ON cohorts(status, created_at) 
    WHERE status = 'DEPLOYING';

-- Partial index for active cohorts (excludes DELETED status)
CREATE INDEX idx_cohorts_active_status 
    ON cohorts(status) 
    WHERE status != 'DELETED';

-- Covering index for list queries (allows index-only scans)
CREATE INDEX idx_cohorts_list_covering 
    ON cohorts(status, created_at DESC) 
    INCLUDE (name, created_by)
    WHERE status != 'DELETED';

-- ========================================
-- Indexes for Job Deployments Table
-- ========================================

-- Basic query indexes
CREATE INDEX idx_job_deployments_cohort_id ON job_deployments(cohort_id);
CREATE INDEX idx_job_deployments_status ON job_deployments(status);

-- Composite index for finding latest deployment per cohort
CREATE INDEX idx_job_deployments_cohort_created 
    ON job_deployments(cohort_id, created_at DESC);

-- ========================================
-- Comments
-- ========================================

COMMENT ON TABLE cohorts IS 'Cohort definitions with behavioral rules';
COMMENT ON TABLE job_deployments IS 'Flink job deployment history and state';
COMMENT ON COLUMN cohorts.rule IS 'JSON rule definition (Window, EventGroups, Conditions)';
COMMENT ON COLUMN cohorts.ttl_seconds IS 'Membership TTL in seconds; NULL means permanent';

COMMENT ON INDEX idx_cohorts_status_created_at IS 
    'Optimizes cleanup job queries for stuck cohorts in DEPLOYING state';
COMMENT ON INDEX idx_job_deployments_cohort_created IS 
    'Optimizes findTopByCohortIdOrderByCreatedAtDesc query for latest deployment lookup';
COMMENT ON INDEX idx_cohorts_active_status IS 
    'Partial index for active cohorts, excludes DELETED status to save space';
COMMENT ON INDEX idx_cohorts_list_covering IS 
    'Covering index for list queries, allows index-only scans';

