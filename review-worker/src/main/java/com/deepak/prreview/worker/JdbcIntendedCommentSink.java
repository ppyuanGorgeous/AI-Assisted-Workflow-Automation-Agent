package com.deepak.prreview.worker;

import com.deepak.prreview.connectors.IntendedCommentSink;
import java.util.UUID;

public final class JdbcIntendedCommentSink implements IntendedCommentSink {

    private final ReviewResultRepository resultRepository;

    public JdbcIntendedCommentSink(ReviewResultRepository resultRepository) {
        this.resultRepository = resultRepository;
    }

    @Override
    public void record(UUID jobId, String body) {
        resultRepository.recordIntendedComment(jobId, body);
    }

    @Override
    public boolean isPosted(UUID jobId) {
        return resultRepository.isCommentPosted(jobId);
    }

    @Override
    public void markPosted(UUID jobId) {
        resultRepository.markCommentPosted(jobId);
    }
}
