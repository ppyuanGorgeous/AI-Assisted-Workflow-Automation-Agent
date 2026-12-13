package com.deepak.prreview.connectors;

import com.deepak.prreview.agent.Tool;
import com.deepak.prreview.agent.ToolCall;
import com.deepak.prreview.agent.ToolResult;
import com.deepak.prreview.common.ChangedFile;
import com.deepak.prreview.common.ReviewContext;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;

public final class ReviewTools {

    private ReviewTools() {
    }

    public static List<Tool> readTools(ContextSource contextSource, ObjectMapper objectMapper) {
        List<Tool> tools = new ArrayList<>();
        tools.add(new ListChangedFilesTool(contextSource, objectMapper));
        tools.add(new FetchDiffTool(contextSource, objectMapper));
        tools.add(new FetchFileContentsTool(contextSource, objectMapper));
        tools.add(new SearchRepositoryTool(contextSource, objectMapper));
        tools.add(new FetchMetadataTool(contextSource, objectMapper));
        return List.copyOf(tools);
    }

    private abstract static class ContextTool implements Tool {

        protected final ContextSource contextSource;
        protected final ObjectMapper objectMapper;

        private ContextTool(ContextSource contextSource, ObjectMapper objectMapper) {
            this.contextSource = contextSource;
            this.objectMapper = objectMapper;
        }

        protected JsonNode objectSchema() {
            ObjectNode schema = objectMapper.createObjectNode();
            schema.put("type", "object");
            schema.putObject("properties");
            schema.putArray("required");
            schema.put("additionalProperties", false);
            return schema;
        }

        protected ToolResult jsonResult(Object value, String summary) {
            try {
                return ToolResult.success(objectMapper.writeValueAsString(value), summary);
            } catch (JsonProcessingException exception) {
                throw new IllegalStateException("Failed to serialize tool result", exception);
            }
        }
    }

    private static final class ListChangedFilesTool extends ContextTool {

        private ListChangedFilesTool(ContextSource source, ObjectMapper mapper) {
            super(source, mapper);
        }

        @Override
        public String name() {
            return "ListChangedFiles";
        }

        @Override
        public JsonNode jsonSchema() {
            return objectSchema();
        }

        @Override
        public ToolResult execute(ToolCall toolCall, ReviewContext reviewContext) {
            List<ChangedFile> files = contextSource.listChangedFiles(reviewContext.metadata().reference());
            return jsonResult(files, "Changed files: " + files.size());
        }
    }

    private static final class FetchDiffTool extends ContextTool {

        private FetchDiffTool(ContextSource source, ObjectMapper mapper) {
            super(source, mapper);
        }

        @Override
        public String name() {
            return "FetchPullRequestDiff";
        }

        @Override
        public JsonNode jsonSchema() {
            return objectSchema();
        }

        @Override
        public ToolResult execute(ToolCall toolCall, ReviewContext reviewContext) {
            String diff = contextSource.fetchDiff(reviewContext.metadata().reference());
            return ToolResult.success(diff, "Fetched diff with " + diff.length() + " characters");
        }
    }

    private static final class FetchFileContentsTool extends ContextTool {

        private FetchFileContentsTool(ContextSource source, ObjectMapper mapper) {
            super(source, mapper);
        }

        @Override
        public String name() {
            return "FetchFileContents";
        }

        @Override
        public JsonNode jsonSchema() {
            ObjectNode schema = (ObjectNode) objectSchema();
            schema.withObject("properties").putObject("path").put("type", "string");
            schema.withArray("required").add("path");
            return schema;
        }

        @Override
        public ToolResult execute(ToolCall toolCall, ReviewContext reviewContext) {
            String path = toolCall.arguments().path("path").asText();
            String content = contextSource.fetchFileContents(
                    reviewContext.metadata().reference(),
                    path,
                    reviewContext.metadata().headSha());
            return ToolResult.success(content, "Fetched file: " + path);
        }
    }

    private static final class SearchRepositoryTool extends ContextTool {

        private SearchRepositoryTool(ContextSource source, ObjectMapper mapper) {
            super(source, mapper);
        }

        @Override
        public String name() {
            return "SearchRepository";
        }

        @Override
        public JsonNode jsonSchema() {
            ObjectNode schema = (ObjectNode) objectSchema();
            schema.withObject("properties").putObject("query").put("type", "string");
            schema.withArray("required").add("query");
            return schema;
        }

        @Override
        public ToolResult execute(ToolCall toolCall, ReviewContext reviewContext) {
            String query = toolCall.arguments().path("query").asText();
            List<String> matches = contextSource.searchRepository(
                    reviewContext.metadata().reference(), query);
            return jsonResult(matches, "Repository matches: " + matches.size());
        }
    }

    private static final class FetchMetadataTool extends ContextTool {

        private FetchMetadataTool(ContextSource source, ObjectMapper mapper) {
            super(source, mapper);
        }

        @Override
        public String name() {
            return "FetchPullRequestMetadata";
        }

        @Override
        public JsonNode jsonSchema() {
            return objectSchema();
        }

        @Override
        public ToolResult execute(ToolCall toolCall, ReviewContext reviewContext) {
            return jsonResult(reviewContext.metadata(), "Fetched pull request metadata");
        }
    }
}
