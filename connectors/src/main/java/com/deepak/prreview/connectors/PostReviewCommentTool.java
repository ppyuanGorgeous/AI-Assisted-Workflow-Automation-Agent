package com.deepak.prreview.connectors;

import com.deepak.prreview.agent.Tool;
import com.deepak.prreview.agent.ToolCall;
import com.deepak.prreview.agent.ToolResult;
import com.deepak.prreview.common.ReviewContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public final class PostReviewCommentTool implements Tool {

    private final ContextSource contextSource;
    private final IntendedCommentSink intendedCommentSink;
    private final ObjectMapper objectMapper;
    private final boolean postingEnabled;
    private final java.util.List<String> allowedRepositories;

    public PostReviewCommentTool(
            ContextSource contextSource,
            IntendedCommentSink intendedCommentSink,
            ObjectMapper objectMapper,
            boolean postingEnabled,
            java.util.List<String> allowedRepositories) {
        this.contextSource = contextSource;
        this.intendedCommentSink = intendedCommentSink;
        this.objectMapper = objectMapper;
        this.postingEnabled = postingEnabled;
        this.allowedRepositories = allowedRepositories;
    }

    @Override
    public String name() {
        return "PostReviewComment";
    }

    @Override
    public JsonNode jsonSchema() {
        ObjectNode schema = objectMapper.createObjectNode();
        schema.put("type", "object");
        schema.put("additionalProperties", false);
        schema.putObject("properties").putObject("body").put("type", "string");
        schema.putArray("required").add("body");
        return schema;
    }

    @Override
    public ToolResult execute(ToolCall toolCall, ReviewContext reviewContext) {
        String body = toolCall.arguments().path("body").asText();
        boolean isAllowedRepo = allowedRepositories == null 
                || allowedRepositories.isEmpty() 
                || allowedRepositories.contains(reviewContext.metadata().reference().repositoryKey());
        boolean shouldPost = postingEnabled && !reviewContext.dryRun() && isAllowedRepo;
        intendedCommentSink.record(reviewContext.jobId(), body);
        if (shouldPost && !intendedCommentSink.isPosted(reviewContext.jobId())) {
            contextSource.postReviewComment(
                    reviewContext.metadata().reference(),
                    reviewContext.metadata().headSha(),
                    body);
            intendedCommentSink.markPosted(reviewContext.jobId());
            return ToolResult.success("posted", "Review comment posted");
        }
        return ToolResult.success("dry-run", "Review comment recorded without posting");
    }

    @Override
    public boolean writesExternalState() {
        return true;
    }
}
