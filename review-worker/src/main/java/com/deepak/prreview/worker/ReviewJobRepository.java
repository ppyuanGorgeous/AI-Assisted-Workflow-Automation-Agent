package com.deepak.prreview.worker;

import com.deepak.prreview.common.JobStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

public class ReviewJobRepository {

    private static final int MAX_FAILURE_REASON_LENGTH = 2_000;

    private final JdbcTemplate jdbcTemplate;

    public ReviewJobRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public UUID enqueue(
            String repository,
            int pullRequestNumber,
            String headSha,
            boolean dryRun,
            String correlationId) {
        UUID jobId = UUID.randomUUID();
        try {
            jdbcTemplate.update("""
                    INSERT INTO review_job(
                        id, repo, pr_number, head_sha, status, attempts, dry_run,
                        available_at, correlation_id, created_at, updated_at)
                    VALUES (?, ?, ?, ?, 'QUEUED', 0, ?, now(), ?, now(), now())
                    """,
                    jobId,
                    repository,
                    pullRequestNumber,
                    headSha,
                    dryRun,
                    correlationId);
            return jobId;
        } catch (DuplicateKeyException duplicateKeyException) {
            return jdbcTemplate.queryForObject("""
                    SELECT id FROM review_job
                    WHERE repo = ? AND pr_number = ? AND head_sha = ?
                    """, UUID.class, repository, pullRequestNumber, headSha);
        }
    }

    @Transactional
    public Optional<ReviewJob> claimNext(Duration leaseDuration) {
        List<ReviewJob> jobs = jdbcTemplate.query("""
                WITH candidate AS (
                    SELECT id
                    FROM review_job
                    WHERE status IN ('QUEUED', 'DEFERRED')
                      AND available_at <= now()
                      AND (lease_until IS NULL OR lease_until < now())
                    ORDER BY available_at, created_at
                    FOR UPDATE SKIP LOCKED
                    LIMIT 1
                )
                UPDATE review_job job
                SET status = 'RUNNING',
                    attempts = attempts + 1,
                    lease_until = now() + (? * interval '1 millisecond'),
                    updated_at = now()
                FROM candidate
                WHERE job.id = candidate.id
                RETURNING job.*
                """, this::mapJob, leaseDuration.toMillis());
        if (jobs.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(jobs.getFirst());
    }

    public void markCompleted(UUID jobId) {
        updateStatus(jobId, JobStatus.COMPLETED, Instant.now(), null);
    }

    public void defer(UUID jobId, Duration delay, String reason) {
        updateStatus(jobId, JobStatus.DEFERRED, Instant.now().plus(delay), reason);
    }

    public void markFailed(UUID jobId, String reason) {
        updateStatus(jobId, JobStatus.FAILED, Instant.now(), reason);
    }

    public long queueDepth() {
        Long depth = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM review_job
                WHERE status IN ('QUEUED', 'DEFERRED')
                """, Long.class);
        return depth == null ? 0 : depth;
    }

    private void updateStatus(UUID jobId, JobStatus status, Instant availableAt, String reason) {
        String safeReason = truncate(reason);
        int updatedRows = jdbcTemplate.update("""
                UPDATE review_job
                SET status = ?, available_at = ?, lease_until = NULL,
                    failure_reason = ?, updated_at = now()
                WHERE id = ?
                """, status.name(), availableAt, safeReason, jobId);
        if (updatedRows != 1) {
            throw new IllegalStateException("Expected to update one review job: " + jobId);
        }
    }

    private String truncate(String reason) {
        if (reason == null || reason.length() <= MAX_FAILURE_REASON_LENGTH) {
            return reason;
        }
        return reason.substring(0, MAX_FAILURE_REASON_LENGTH);
    }

    private ReviewJob mapJob(ResultSet resultSet, int rowNumber) throws SQLException {
        java.sql.Timestamp leaseTimestamp = resultSet.getTimestamp("lease_until");
        return new ReviewJob(
                resultSet.getObject("id", UUID.class),
                resultSet.getString("repo"),
                resultSet.getInt("pr_number"),
                resultSet.getString("head_sha"),
                JobStatus.valueOf(resultSet.getString("status")),
                resultSet.getInt("attempts"),
                resultSet.getBoolean("dry_run"),
                resultSet.getTimestamp("available_at").toInstant(),
                leaseTimestamp == null ? null : leaseTimestamp.toInstant(),
                resultSet.getString("correlation_id"));
    }
}
