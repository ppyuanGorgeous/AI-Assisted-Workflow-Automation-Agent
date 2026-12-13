package com.deepak.prreview.common;

import java.util.List;
import java.util.UUID;

public record ReviewContext(
        UUID jobId,
        PullRequestMetadata metadata,
        List<ChangedFile> changedFiles,
        boolean dryRun,
        String correlationId) {

    public ReviewContext {
        changedFiles = List.copyOf(changedFiles);
    }
}
