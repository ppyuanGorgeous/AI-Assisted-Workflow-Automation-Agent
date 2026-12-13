package com.deepak.prreview.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.deepak.prreview.common.AgentException;
import com.deepak.prreview.common.PullRequestMetadata;
import com.deepak.prreview.common.PullRequestRef;
import com.deepak.prreview.common.ReviewContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AgentRuntimeTest {

    private static final String EMPTY_REVIEW = "{\"findings\":[]}";

    private ObjectMapper objectMapper;
    private ReviewContext reviewContext;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        PullRequestRef reference = new PullRequestRef("acme", "payments", 7);
        PullRequestMetadata metadata = new PullRequestMetadata(
                reference, "Title", "Body", "author", "base", "head", List.of());
        reviewContext = new ReviewContext(
                UUID.randomUUID(), metadata, List.of(), true, "correlation");
    }

    @Test
    void rejectsToolOutsideAllowListWithoutExecutingApprovedTool() {
        CountingTool approvedTool = new CountingTool(objectMapper);
        ToolCall unapprovedCall = new ToolCall(
                "call-1", "DeleteRepository", objectMapper.createObjectNode());
        FakeLlmClient llmClient = new FakeLlmClient(List.of(
                toolTurn(unapprovedCall),
                finalTurn(EMPTY_REVIEW)));

        AgentRunResult result = runtime(llmClient, List.of(approvedTool), 8, 2).run(
                "instructions", reviewContext);

        assertThat(result.output().findings()).isEmpty();
        assertThat(approvedTool.executionCount()).isZero();
    }

    @Test
    void rejectsMalformedArgumentsAndFeedsBackError() {
        CountingTool approvedTool = new CountingTool(objectMapper);
        ToolCall malformedCall = new ToolCall(
                "call-1", approvedTool.name(), objectMapper.createObjectNode());
        FakeLlmClient llmClient = new FakeLlmClient(List.of(
                toolTurn(malformedCall),
                finalTurn(EMPTY_REVIEW)));

        runtime(llmClient, List.of(approvedTool), 8, 2).run("instructions", reviewContext);

        assertThat(approvedTool.executionCount()).isZero();
    }

    @Test
    void stopsAtMaximumIterations() {
        CountingTool approvedTool = new CountingTool(objectMapper);
        List<LlmTurn> turns = new ArrayList<>();
        for (int iteration = 0; iteration < 3; iteration++) {
            turns.add(toolTurn(validCall(approvedTool, "value-" + iteration)));
        }

        AgentRunResult result = runtime(
                new FakeLlmClient(turns), List.of(approvedTool), 3, 100).run(
                "instructions", reviewContext);

        assertThat(result.stopReason()).isEqualTo("MAX_TOOL_ITERATIONS");
        assertThat(approvedTool.executionCount()).isEqualTo(3);
    }

    @Test
    void detectsRepeatedIdenticalCalls() {
        CountingTool approvedTool = new CountingTool(objectMapper);
        ToolCall repeatedCall = validCall(approvedTool, "same");
        FakeLlmClient llmClient = new FakeLlmClient(List.of(
                toolTurn(repeatedCall),
                toolTurn(repeatedCall)));

        AgentRunResult result = runtime(llmClient, List.of(approvedTool), 8, 1).run(
                "instructions", reviewContext);

        assertThat(result.stopReason()).isEqualTo("OSCILLATION_DETECTED");
        assertThat(approvedTool.executionCount()).isEqualTo(1);
    }

    @Test
    void rejectsInvalidStructuredOutput() {
        FakeLlmClient llmClient = new FakeLlmClient(List.of(finalTurn("{\"findings\":[{}]}")));

        assertThatThrownBy(() -> runtime(llmClient, List.of(), 8, 2).run(
                "instructions", reviewContext))
                .isInstanceOf(AgentException.class)
                .hasMessageContaining("schema validation");
    }

    private AgentRuntime runtime(
            LlmClient llmClient,
            List<Tool> tools,
            int maxIterations,
            int repeatedCallLimit) {
        AgentBounds bounds = new AgentBounds(
                maxIterations,
                10_000,
                100_000,
                Duration.ofMinutes(1),
                repeatedCallLimit);
        return new AgentRuntime(
                llmClient,
                tools,
                new JsonSchemaGuard(),
                new ReviewOutputValidator(objectMapper),
                new NoOpAgentStepSink(),
                new InMemoryBudgetGuard(10_000, 100_000),
                bounds,
                Clock.systemUTC(),
                objectMapper,
                new NoOpAgentMetrics());
    }

    private ToolCall validCall(CountingTool tool, String value) {
        com.fasterxml.jackson.databind.node.ObjectNode arguments = objectMapper.createObjectNode();
        arguments.put("value", value);
        return new ToolCall("call-" + value, tool.name(), arguments);
    }

    private LlmTurn toolTurn(ToolCall toolCall) {
        return new LlmTurn(List.of(toolCall), null, 10, 5, 1, 1);
    }

    private LlmTurn finalTurn(String finalJson) {
        return new LlmTurn(List.of(), finalJson, 10, 5, 1, 1);
    }

    private static final class CountingTool implements Tool {

        private final ObjectMapper objectMapper;
        private final AtomicInteger executionCount = new AtomicInteger();

        private CountingTool(ObjectMapper objectMapper) {
            this.objectMapper = objectMapper;
        }

        @Override
        public String name() {
            return "CountingTool";
        }

        @Override
        public JsonNode jsonSchema() {
            com.fasterxml.jackson.databind.node.ObjectNode schema = objectMapper.createObjectNode();
            schema.put("type", "object");
            schema.put("additionalProperties", false);
            schema.putObject("properties").putObject("value").put("type", "string");
            schema.putArray("required").add("value");
            return schema;
        }

        @Override
        public ToolResult execute(ToolCall toolCall, ReviewContext context) {
            executionCount.incrementAndGet();
            return ToolResult.success("ok", "ok");
        }

        private int executionCount() {
            return executionCount.get();
        }
    }
}
