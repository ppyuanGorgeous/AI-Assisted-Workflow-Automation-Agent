package com.deepak.prreview.cli;

import com.deepak.prreview.agent.AgentBounds;
import com.deepak.prreview.agent.AgentRunResult;
import com.deepak.prreview.agent.AgentRuntime;
import com.deepak.prreview.agent.DeterministicReviewLlmClient;
import com.deepak.prreview.agent.InMemoryBudgetGuard;
import com.deepak.prreview.agent.JsonSchemaGuard;
import com.deepak.prreview.agent.NoOpAgentStepSink;
import com.deepak.prreview.agent.NoOpAgentMetrics;
import com.deepak.prreview.agent.ReviewOutputValidator;
import com.deepak.prreview.agent.Tool;
import com.deepak.prreview.common.ChangedFile;
import com.deepak.prreview.common.PullRequestMetadata;
import com.deepak.prreview.common.PullRequestRef;
import com.deepak.prreview.common.ReviewContext;
import com.deepak.prreview.connectors.ContextSource;
import com.deepak.prreview.connectors.FixtureContextSource;
import com.deepak.prreview.connectors.ReviewTools;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

public final class ReviewCli {

    private static final String DEFAULT_PR_URL = "https://github.com/example/payments/pull/42";

    private ReviewCli() {
    }

    public static void main(String[] arguments) throws Exception {
        String pullRequestUrl = arguments.length == 0 ? DEFAULT_PR_URL : arguments[0];
        PullRequestRef reference = parsePullRequestUrl(pullRequestUrl);
        ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
        ContextSource contextSource = new FixtureContextSource(objectMapper);
        PullRequestMetadata metadata = contextSource.fetchMetadata(reference);
        List<ChangedFile> changedFiles = contextSource.listChangedFiles(reference);
        ReviewContext reviewContext = new ReviewContext(
                UUID.randomUUID(),
                metadata,
                changedFiles,
                true,
                UUID.randomUUID().toString());

        AgentBounds bounds = AgentBounds.productionDefaults();
        List<Tool> tools = ReviewTools.readTools(contextSource, objectMapper);
        AgentRuntime runtime = new AgentRuntime(
                new DeterministicReviewLlmClient(objectMapper),
                tools,
                new JsonSchemaGuard(),
                new ReviewOutputValidator(objectMapper),
                new NoOpAgentStepSink(),
                new InMemoryBudgetGuard(
                        bounds.maxTokensPerReview(),
                        bounds.maxCostMicrosPerReview()),
                bounds,
                Clock.systemUTC(),
                objectMapper,
                new NoOpAgentMetrics());
        AgentRunResult result = runtime.run(loadPrompt(), reviewContext);
        org.slf4j.LoggerFactory.getLogger(ReviewCli.class).info(
                "{}",
                objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(result.output()));
    }

    static PullRequestRef parsePullRequestUrl(String pullRequestUrl) {
        java.net.URI uri = java.net.URI.create(pullRequestUrl);
        String[] pathParts = uri.getPath().split("/");
        if (pathParts.length != 5 || !"pull".equals(pathParts[3])) {
            throw new IllegalArgumentException(
                    "Expected a GitHub pull request URL such as https://github.com/owner/repo/pull/42");
        }
        return new PullRequestRef(pathParts[1], pathParts[2], Integer.parseInt(pathParts[4]));
    }

    private static String loadPrompt() {
        try (InputStream inputStream = ReviewCli.class.getResourceAsStream(
                "/prompts/review-system-v1.txt")) {
            if (inputStream == null) {
                throw new IllegalStateException("Review prompt template is missing");
            }
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to load review prompt template", exception);
        }
    }
}
