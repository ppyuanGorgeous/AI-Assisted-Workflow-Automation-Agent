package com.deepak.prreview.webhook;

import com.deepak.prreview.agent.AgentBounds;
import com.deepak.prreview.agent.AgentRuntime;
import com.deepak.prreview.agent.BudgetGuard;
import com.deepak.prreview.agent.DeterministicReviewLlmClient;
import com.deepak.prreview.agent.JsonSchemaGuard;
import com.deepak.prreview.agent.LlmClient;
import com.deepak.prreview.agent.OpenAiResponsesClient;
import com.deepak.prreview.agent.ReviewOutputValidator;
import com.deepak.prreview.agent.Tool;
import com.deepak.prreview.connectors.ContextSource;
import com.deepak.prreview.connectors.FixtureContextSource;
import com.deepak.prreview.connectors.GitHubContextSource;
import com.deepak.prreview.connectors.PostReviewCommentTool;
import com.deepak.prreview.connectors.ReviewTools;
import com.deepak.prreview.worker.DeliveryRepository;
import com.deepak.prreview.worker.JdbcAgentStepSink;
import com.deepak.prreview.worker.JdbcIntendedCommentSink;
import com.deepak.prreview.worker.MicrometerAgentMetrics;
import com.deepak.prreview.worker.RedisBudgetGuard;
import com.deepak.prreview.worker.ReviewActionService;
import com.deepak.prreview.worker.ReviewJobProcessor;
import com.deepak.prreview.worker.ReviewJobRepository;
import com.deepak.prreview.worker.ReviewResultRepository;
import com.deepak.prreview.worker.ReviewWorker;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
public class ApplicationConfiguration {

    @Bean
    CorrelationIdFilter correlationIdFilter() {
        return new CorrelationIdFilter();
    }

    @Bean
    WebhookSignatureVerifier webhookSignatureVerifier(
            @Value("${review.webhook.secret}") String webhookSecret) {
        return new WebhookSignatureVerifier(webhookSecret);
    }

    @Bean
    ReviewJobRepository reviewJobRepository(JdbcTemplate jdbcTemplate) {
        return new ReviewJobRepository(jdbcTemplate);
    }

    @Bean
    DeliveryRepository deliveryRepository(JdbcTemplate jdbcTemplate) {
        return new DeliveryRepository(jdbcTemplate);
    }

    @Bean
    ReviewResultRepository reviewResultRepository(JdbcTemplate jdbcTemplate) {
        return new ReviewResultRepository(jdbcTemplate);
    }

    @Bean
    JdbcAgentStepSink jdbcAgentStepSink(JdbcTemplate jdbcTemplate) {
        return new JdbcAgentStepSink(jdbcTemplate);
    }

    @Bean
    WebhookService webhookService(
            DeliveryRepository deliveryRepository,
            ReviewJobRepository reviewJobRepository,
            RedisDeliveryDeduplicator redisDeduplicator) {
        return new WebhookService(deliveryRepository, reviewJobRepository, redisDeduplicator);
    }

    @Bean
    RedisDeliveryDeduplicator redisDeliveryDeduplicator(StringRedisTemplate redisTemplate) {
        return new RedisDeliveryDeduplicator(redisTemplate);
    }

    @Bean
    ContextSource contextSource(
            @Value("${review.context-mode:fixture}") String contextMode,
            @Value("${review.github.base-url:https://api.github.com}") String githubBaseUrl,
            @Value("${GITHUB_TOKEN:}") String githubToken,
            ObjectMapper objectMapper,
            MeterRegistry meterRegistry) {
        if ("github".equalsIgnoreCase(contextMode)) {
            return new GitHubContextSource(githubBaseUrl, githubToken, objectMapper, meterRegistry);
        }
        return new FixtureContextSource(objectMapper);
    }

    @Bean
    LlmClient llmClient(
            @Value("${review.llm-mode:fake}") String llmMode,
            @Value("${review.openai.base-url:https://api.openai.com}") String openAiBaseUrl,
            @Value("${OPENAI_API_KEY:}") String openAiApiKey,
            @Value("${review.openai.model:gpt-5.5}") String model,
            @Value("${review.openai.input-cost-micros-per-million:0}") long inputCost,
            @Value("${review.openai.output-cost-micros-per-million:0}") long outputCost,
            ObjectMapper objectMapper,
            MeterRegistry meterRegistry) {
        if ("openai".equalsIgnoreCase(llmMode)) {
            return new OpenAiResponsesClient(
                    openAiBaseUrl,
                    openAiApiKey,
                    model,
                    inputCost,
                    outputCost,
                    objectMapper,
                    meterRegistry);
        }
        return new DeterministicReviewLlmClient(objectMapper);
    }

    @Bean
    AgentBounds agentBounds(
            @Value("${review.bounds.max-iterations:8}") int maxIterations,
            @Value("${review.bounds.max-tokens:32000}") int maxTokens,
            @Value("${review.bounds.max-cost-micros:500000}") long maxCostMicros,
            @Value("${review.bounds.max-wall-clock-seconds:600}") long maxWallClockSeconds,
            @Value("${review.bounds.repeated-call-limit:2}") int repeatedCallLimit) {
        return new AgentBounds(
                maxIterations,
                maxTokens,
                maxCostMicros,
                java.time.Duration.ofSeconds(maxWallClockSeconds),
                repeatedCallLimit);
    }

    @Bean
    BudgetGuard budgetGuard(
            StringRedisTemplate redisTemplate,
            AgentBounds bounds) {
        return new RedisBudgetGuard(
                redisTemplate,
                bounds.maxTokensPerReview(),
                bounds.maxCostMicrosPerReview());
    }

    @Bean
    AgentRuntime agentRuntime(
            LlmClient llmClient,
            ContextSource contextSource,
            ObjectMapper objectMapper,
            JdbcAgentStepSink agentStepSink,
            BudgetGuard budgetGuard,
            AgentBounds bounds,
            MeterRegistry meterRegistry) {
        List<Tool> tools = ReviewTools.readTools(contextSource, objectMapper);
        return new AgentRuntime(
                llmClient,
                tools,
                new JsonSchemaGuard(),
                new ReviewOutputValidator(objectMapper),
                agentStepSink,
                budgetGuard,
                bounds,
                Clock.systemUTC(),
                objectMapper,
                new MicrometerAgentMetrics(meterRegistry));
    }

    @Bean
    ReviewActionService reviewActionService(
            ContextSource contextSource,
            ReviewResultRepository resultRepository,
            ObjectMapper objectMapper,
            @Value("${review.posting-enabled:false}") boolean postingEnabled,
            @Value("${review.allowed-repositories:}") List<String> allowedRepositories) {
        PostReviewCommentTool postReviewCommentTool = new PostReviewCommentTool(
                contextSource,
                new JdbcIntendedCommentSink(resultRepository),
                objectMapper,
                postingEnabled,
                allowedRepositories);
        return new ReviewActionService(postReviewCommentTool, objectMapper);
    }

    @Bean
    ReviewJobProcessor reviewJobProcessor(
            ContextSource contextSource,
            AgentRuntime agentRuntime,
            ReviewResultRepository resultRepository,
            ReviewActionService actionService,
            MeterRegistry meterRegistry) {
        return new ReviewJobProcessor(
                contextSource,
                agentRuntime,
                resultRepository,
                actionService,
                meterRegistry,
                loadReviewInstructions());
    }

    @Bean
    ReviewWorker reviewWorker(
            ReviewJobRepository jobRepository,
            ReviewJobProcessor jobProcessor,
            MeterRegistry meterRegistry) {
        return new ReviewWorker(jobRepository, jobProcessor, meterRegistry);
    }

    private String loadReviewInstructions() {
        ClassPathResource resource = new ClassPathResource("prompts/review-system-v1.txt");
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Review prompt template is missing", exception);
        }
    }
}
