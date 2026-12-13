CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE review_job (
    id UUID PRIMARY KEY,
    repo VARCHAR(300) NOT NULL,
    pr_number INTEGER NOT NULL CHECK (pr_number > 0),
    head_sha VARCHAR(64) NOT NULL,
    status VARCHAR(20) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    dry_run BOOLEAN NOT NULL DEFAULT TRUE,
    available_at TIMESTAMPTZ NOT NULL,
    lease_until TIMESTAMPTZ,
    failure_reason VARCHAR(2000),
    correlation_id VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_review_job_idempotency UNIQUE (repo, pr_number, head_sha)
);

CREATE INDEX idx_review_job_claim
    ON review_job(status, available_at, lease_until, created_at);

CREATE TABLE review_finding (
    id UUID PRIMARY KEY,
    job_id UUID NOT NULL REFERENCES review_job(id),
    dimension VARCHAR(30) NOT NULL,
    severity VARCHAR(20) NOT NULL,
    file_path VARCHAR(1000) NOT NULL,
    line_number INTEGER NOT NULL CHECK (line_number > 0),
    problem TEXT NOT NULL,
    impact TEXT NOT NULL,
    fix TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_review_finding UNIQUE(job_id, file_path, line_number, problem)
);

CREATE INDEX idx_review_finding_job_id ON review_finding(job_id);

CREATE TABLE agent_step (
    id UUID PRIMARY KEY,
    job_id UUID NOT NULL REFERENCES review_job(id),
    iteration INTEGER NOT NULL,
    tool_name VARCHAR(200) NOT NULL,
    tool_args_json JSONB NOT NULL,
    tool_result_summary TEXT NOT NULL,
    tokens_input INTEGER NOT NULL,
    tokens_output INTEGER NOT NULL,
    cost_micros BIGINT NOT NULL,
    latency_ms BIGINT NOT NULL,
    trace_id VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_agent_step_job_id ON agent_step(job_id);
CREATE INDEX idx_agent_step_trace_id ON agent_step(trace_id);

CREATE TABLE processed_delivery (
    delivery_id VARCHAR(200) PRIMARY KEY,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE intended_review_comment (
    id UUID PRIMARY KEY,
    job_id UUID NOT NULL REFERENCES review_job(id),
    body TEXT NOT NULL,
    posted BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_intended_review_comment_job UNIQUE(job_id)
);

CREATE INDEX idx_intended_review_comment_job_id ON intended_review_comment(job_id);
