package com.deepak.prreview.connectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.deepak.prreview.agent.ToolCall;
import com.deepak.prreview.common.ChangedFile;
import com.deepak.prreview.common.PullRequestMetadata;
import com.deepak.prreview.common.PullRequestRef;
import com.deepak.prreview.common.ReviewContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PostReviewCommentToolTest {

    @Test
    void failedPostIsRetriedAndMarkedOnlyAfterSuccess() {
        ObjectMapper objectMapper = new ObjectMapper();
        RecordingCommentSink commentSink = new RecordingCommentSink();
        FailingOnceContextSource contextSource = new FailingOnceContextSource();
        PostReviewCommentTool tool = new PostReviewCommentTool(
                contextSource, commentSink, objectMapper, true, List.of());
        ReviewContext reviewContext = reviewContext(false);
        com.fasterxml.jackson.databind.node.ObjectNode arguments = objectMapper.createObjectNode();
        arguments.put("body", "review");
        ToolCall toolCall = new ToolCall("call-1", tool.name(), arguments);

        assertThatThrownBy(() -> tool.execute(toolCall, reviewContext))
                .isInstanceOf(IllegalStateException.class);
        assertThat(commentSink.posted).isFalse();

        tool.execute(toolCall, reviewContext);

        assertThat(contextSource.attempts).isEqualTo(2);
        assertThat(commentSink.posted).isTrue();
    }

    @Test
    void dryRunRecordsWithoutPosting() {
        ObjectMapper objectMapper = new ObjectMapper();
        RecordingCommentSink commentSink = new RecordingCommentSink();
        FailingOnceContextSource contextSource = new FailingOnceContextSource();
        PostReviewCommentTool tool = new PostReviewCommentTool(
                contextSource, commentSink, objectMapper, true, List.of());
        com.fasterxml.jackson.databind.node.ObjectNode arguments = objectMapper.createObjectNode();
        arguments.put("body", "review");

        tool.execute(new ToolCall("call-1", tool.name(), arguments), reviewContext(true));

        assertThat(commentSink.recorded).isTrue();
        assertThat(contextSource.attempts).isZero();
    }

    @Test
    void doesNotPostWhenRepositoryNotInAllowList() {
        ObjectMapper objectMapper = new ObjectMapper();
        RecordingCommentSink commentSink = new RecordingCommentSink();
        FailingOnceContextSource contextSource = new FailingOnceContextSource();
        PostReviewCommentTool tool = new PostReviewCommentTool(
                contextSource, commentSink, objectMapper, true, List.of("other/repo"));
        com.fasterxml.jackson.databind.node.ObjectNode arguments = objectMapper.createObjectNode();
        arguments.put("body", "review");

        tool.execute(new ToolCall("call-1", tool.name(), arguments), reviewContext(false));

        assertThat(commentSink.recorded).isTrue();
        assertThat(contextSource.attempts).isZero();
    }

    @Test
    void postsWhenRepositoryIsInAllowList() {
        ObjectMapper objectMapper = new ObjectMapper();
        RecordingCommentSink commentSink = new RecordingCommentSink();
        FailingOnceContextSource contextSource = new FailingOnceContextSource();
        PostReviewCommentTool tool = new PostReviewCommentTool(
                contextSource, commentSink, objectMapper, true, List.of("acme/payments"));
        ReviewContext reviewContext = reviewContext(false);
        com.fasterxml.jackson.databind.node.ObjectNode arguments = objectMapper.createObjectNode();
        arguments.put("body", "review");
        ToolCall toolCall = new ToolCall("call-1", tool.name(), arguments);

        assertThatThrownBy(() -> tool.execute(toolCall, reviewContext))
                .isInstanceOf(IllegalStateException.class);
    }

    private ReviewContext reviewContext(boolean dryRun) {
        PullRequestRef reference = new PullRequestRef("acme", "payments", 7);
        PullRequestMetadata metadata = new PullRequestMetadata(
                reference, "Title", "Body", "author", "base", "head", List.of());
        return new ReviewContext(UUID.randomUUID(), metadata, List.of(), dryRun, "correlation");
    }

    private static final class RecordingCommentSink implements IntendedCommentSink {

        private boolean recorded;
        private boolean posted;

        @Override
        public void record(UUID jobId, String body) {
            recorded = true;
        }

        @Override
        public boolean isPosted(UUID jobId) {
            return posted;
        }

        @Override
        public void markPosted(UUID jobId) {
            posted = true;
        }
    }

    private static final class FailingOnceContextSource implements ContextSource {

        private int attempts;

        @Override
        public PullRequestMetadata fetchMetadata(PullRequestRef reference) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ChangedFile> listChangedFiles(PullRequestRef reference) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String fetchDiff(PullRequestRef reference) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String fetchFileContents(PullRequestRef reference, String path, String ref) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<String> searchRepository(PullRequestRef reference, String query) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void postReviewComment(PullRequestRef reference, String headSha, String body) {
            attempts++;
            if (attempts == 1) {
                throw new IllegalStateException("simulated failure");
            }
        }
    }
}
