package com.deepak.prreview.connectors;

import com.deepak.prreview.common.AgentException;
import com.deepak.prreview.common.ChangedFile;
import com.deepak.prreview.common.PullRequestMetadata;
import com.deepak.prreview.common.PullRequestRef;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public final class FixtureContextSource implements ContextSource {

    private static final String FIXTURE_PATH = "/fixtures/pull-request.json";

    private final ObjectMapper objectMapper;

    public FixtureContextSource(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public PullRequestMetadata fetchMetadata(PullRequestRef reference) {
        JsonNode root = readFixture();
        return new PullRequestMetadata(
                reference,
                root.path("title").asText(),
                root.path("body").asText(),
                root.path("author").asText(),
                root.path("baseSha").asText(),
                root.path("headSha").asText(),
                List.of("fixture"));
    }

    @Override
    public List<ChangedFile> listChangedFiles(PullRequestRef reference) {
        JsonNode root = readFixture();
        List<ChangedFile> changedFiles = new ArrayList<>();
        for (JsonNode fileNode : root.path("files")) {
            changedFiles.add(new ChangedFile(
                    fileNode.path("path").asText(),
                    fileNode.path("status").asText(),
                    fileNode.path("additions").asInt(),
                    fileNode.path("deletions").asInt(),
                    fileNode.path("patch").asText()));
        }
        return changedFiles;
    }

    @Override
    public String fetchDiff(PullRequestRef reference) {
        return readFixture().path("diff").asText();
    }

    @Override
    public String fetchFileContents(PullRequestRef reference, String path, String ref) {
        JsonNode files = readFixture().path("contents");
        JsonNode content = files.get(path);
        if (content == null) {
            throw new AgentException("Fixture file not found: " + path);
        }
        return content.asText();
    }

    @Override
    public List<String> searchRepository(PullRequestRef reference, String query) {
        List<String> matches = new ArrayList<>();
        JsonNode contents = readFixture().path("contents");
        for (java.util.Map.Entry<String, JsonNode> entry : contents.properties()) {
            if (entry.getValue().asText().contains(query)) {
                matches.add(entry.getKey());
            }
        }
        return matches;
    }

    @Override
    public void postReviewComment(PullRequestRef reference, String headSha, String body) {
        throw new UnsupportedOperationException("Fixture context is read-only");
    }

    private JsonNode readFixture() {
        try (InputStream inputStream = FixtureContextSource.class.getResourceAsStream(FIXTURE_PATH)) {
            if (inputStream == null) {
                throw new AgentException("Recorded pull request fixture is missing");
            }
            return objectMapper.readTree(inputStream);
        } catch (IOException exception) {
            throw new AgentException("Failed to read pull request fixture", exception);
        }
    }
}
