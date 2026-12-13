package com.deepak.prreview.worker;

import com.deepak.prreview.common.ReviewFinding;
import com.deepak.prreview.common.ReviewOutput;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

public class ReviewResultRepository {

    private final JdbcTemplate jdbcTemplate;

    public ReviewResultRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public void saveFindings(UUID jobId, ReviewOutput output) {
        for (ReviewFinding finding : output.findings()) {
            jdbcTemplate.update("""
                    INSERT INTO review_finding(
                        id, job_id, dimension, severity, file_path, line_number,
                        problem, impact, fix, created_at)
                    VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, ?, ?, ?, now())
                    ON CONFLICT (job_id, file_path, line_number, problem) DO NOTHING
                    """,
                    jobId,
                    finding.dimension().name(),
                    finding.severity().name(),
                    finding.filePath(),
                    finding.line(),
                    finding.problem(),
                    finding.impact(),
                    finding.fix());
        }
    }

    public void recordIntendedComment(UUID jobId, String body) {
        jdbcTemplate.update("""
                INSERT INTO intended_review_comment(id, job_id, body, posted, created_at)
                VALUES (gen_random_uuid(), ?, ?, false, now())
                ON CONFLICT (job_id) DO NOTHING
                """, jobId, body);
    }

    public boolean isCommentPosted(UUID jobId) {
        Boolean posted = jdbcTemplate.queryForObject("""
                SELECT posted FROM intended_review_comment WHERE job_id = ?
                """, Boolean.class, jobId);
        return Boolean.TRUE.equals(posted);
    }

    public void markCommentPosted(UUID jobId) {
        int updatedRows = jdbcTemplate.update("""
                UPDATE intended_review_comment SET posted = true WHERE job_id = ?
                """, jobId);
        if (updatedRows != 1) {
            throw new IllegalStateException("Expected one intended comment row for job: " + jobId);
        }
    }
}
