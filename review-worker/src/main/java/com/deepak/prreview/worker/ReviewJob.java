package com.deepak.prreview.worker;

import com.deepak.prreview.common.JobStatus;
import java.time.Instant;
import java.util.UUID;

public record ReviewJob(
        UUID id,
        String repository,
        int pullRequestNumber,
        String headSha,
        JobStatus status,
        int attempts,
        boolean dryRun,
        Instant availableAt,
        Instant leaseUntil,
        String correlationId) {
}
