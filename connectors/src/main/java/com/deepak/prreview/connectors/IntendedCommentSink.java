package com.deepak.prreview.connectors;

import java.util.UUID;

public interface IntendedCommentSink {

    void record(UUID jobId, String body);

    boolean isPosted(UUID jobId);

    void markPosted(UUID jobId);
}
