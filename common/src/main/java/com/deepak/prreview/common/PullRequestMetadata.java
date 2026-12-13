package com.deepak.prreview.common;

import java.util.List;

public record PullRequestMetadata(
        PullRequestRef reference,
        String title,
        String body,
        String author,
        String baseSha,
        String headSha,
        List<String> labels) {

    public PullRequestMetadata {
        labels = List.copyOf(labels);
    }
}
