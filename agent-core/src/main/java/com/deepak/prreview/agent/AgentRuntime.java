package com.deepak.prreview.agent;

import com.deepak.prreview.common.AgentException;
import com.deepak.prreview.common.ReviewContext;
import com.deepak.prreview.common.ReviewOutput;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AgentRuntime {

    private static final Logger LOGGER = LoggerFactory.getLogger(AgentRuntime.class);
    private static final String STOP_FINAL = "FINAL_ANSWER";
    private static final String STOP_ITERATIONS = "MAX_TOOL_ITERATIONS";
    private static final String STOP_WALL_CLOCK = "MAX_WALL_CLOCK";
    private static final String STOP_OSCILLATION = "OSCILLATION_DETECTED";

    private final LlmClient llmClient;
    private final Map<String, Tool> allowedTools;
    private final JsonSchemaGuard schemaGuard;
    private final ReviewOutputValidator outputValidator;
    private final AgentStepSink agentStepSink;
    private final BudgetGuard budgetGuard;
    private final AgentBounds bounds;
    private final Clock clock;
    private final ObjectMapper objectMapper;
    private final AgentMetrics agentMetrics;
    private final Tracer tracer;

    public AgentRuntime(
            LlmClient llmClient,
            List<Tool> allowedTools,
            JsonSchemaGuard schemaGuard,
            ReviewOutputValidator outputValidator,
            AgentStepSink agentStepSink,
            BudgetGuard budgetGuard,
            AgentBounds bounds,
            Clock clock,
            ObjectMapper objectMapper,
            AgentMetrics agentMetrics) {
        this.llmClient = llmClient;
        this.allowedTools = indexTools(allowedTools);
        this.schemaGuard = schemaGuard;
        this.outputValidator = outputValidator;
        this.agentStepSink = agentStepSink;
        this.budgetGuard = budgetGuard;
        this.bounds = bounds;
        this.clock = clock;
        this.objectMapper = objectMapper;
        this.agentMetrics = agentMetrics;
        this.tracer = GlobalOpenTelemetry.getTracer("pr-review-agent");
    }

    public AgentRunResult run(String instructions, ReviewContext reviewContext) {
        Instant startedAt = clock.instant();
        List<LlmMessage> transcript = new ArrayList<>();
        transcript.add(LlmMessage.user(buildTask(reviewContext)));
        Map<String, Integer> callCounts = new HashMap<>();
        int totalTokens = 0;
        long totalCostMicros = 0;

        for (int iteration = 1; iteration <= bounds.maxToolIterations(); iteration++) {
            if (Duration.between(startedAt, clock.instant()).compareTo(bounds.maxWallClockPerReview()) >= 0) {
                return stoppedResult(STOP_WALL_CLOCK, iteration - 1, totalTokens, totalCostMicros);
            }
            LlmTurn turn = callModel(instructions, transcript, totalTokens);
            int turnTokens = turn.inputTokens() + turn.outputTokens();
            budgetGuard.reserve(reviewContext.jobId(), turnTokens, turn.costMicros());
            totalTokens += turnTokens;
            totalCostMicros += turn.costMicros();

            if (turn.hasFinalAnswer()) {
                ReviewOutput output = outputValidator.parse(turn.finalJson());
                recordFinalStep(reviewContext, iteration, turn, output);
                agentMetrics.recordIterations(iteration);
                return new AgentRunResult(output, STOP_FINAL, iteration, totalTokens, totalCostMicros);
            }
            String stopReason = executeToolCalls(reviewContext, transcript, callCounts, turn, iteration);
            if (stopReason != null) {
                return stoppedResult(stopReason, iteration, totalTokens, totalCostMicros);
            }
        }
        return stoppedResult(STOP_ITERATIONS, bounds.maxToolIterations(), totalTokens, totalCostMicros);
    }

    private LlmTurn callModel(String instructions, List<LlmMessage> transcript, int totalTokens) {
        int remainingTokens = bounds.maxTokensPerReview() - totalTokens;
        if (remainingTokens <= 0) {
            throw new AgentException("Review token budget exhausted before model call");
        }
        LlmRequest request = new LlmRequest(
                instructions,
                toolSchemas(),
                transcript,
                remainingTokens);
        Span llmSpan = tracer.spanBuilder("llm.call").startSpan();
        Scope scope = llmSpan.makeCurrent();
        try {
            LlmTurn turn = llmClient.next(request);
            llmSpan.setAttribute("llm.tokens.input", turn.inputTokens());
            llmSpan.setAttribute("llm.tokens.output", turn.outputTokens());
            llmSpan.setAttribute("llm.cost_micros", turn.costMicros());
            agentMetrics.recordLlmUsage(
                    turn.inputTokens(), turn.outputTokens(), turn.costMicros());
            return turn;
        } catch (RuntimeException exception) {
            llmSpan.recordException(exception);
            throw exception;
        } finally {
            scope.close();
            llmSpan.end();
        }
    }

    private String executeToolCalls(
            ReviewContext reviewContext,
            List<LlmMessage> transcript,
            Map<String, Integer> callCounts,
            LlmTurn turn,
            int iteration) {
        if (turn.toolCalls().isEmpty()) {
            throw new AgentException("LLM returned neither tool calls nor a final answer");
        }
        for (ToolCall toolCall : turn.toolCalls()) {
            String stopReason = executeOneTool(reviewContext, transcript, callCounts, turn, iteration, toolCall);
            if (stopReason != null) {
                return stopReason;
            }
        }
        return null;
    }

    private String executeOneTool(
            ReviewContext reviewContext,
            List<LlmMessage> transcript,
            Map<String, Integer> callCounts,
            LlmTurn turn,
            int iteration,
            ToolCall toolCall) {
        Span toolSpan = tracer.spanBuilder("tool." + toolCall.name()).startSpan();
        toolSpan.setAttribute("tool.name", toolCall.name());
        Scope scope = toolSpan.makeCurrent();
        try {
            return executeValidatedTool(
                    reviewContext, transcript, callCounts, turn, iteration, toolCall);
        } catch (RuntimeException exception) {
            toolSpan.recordException(exception);
            throw exception;
        } finally {
            scope.close();
            toolSpan.end();
        }
    }

    private String executeValidatedTool(
            ReviewContext reviewContext,
            List<LlmMessage> transcript,
            Map<String, Integer> callCounts,
            LlmTurn turn,
            int iteration,
            ToolCall toolCall) {
        Tool tool = allowedTools.get(toolCall.name());
        if (tool == null) {
            LOGGER.warn("Rejected non-allow-listed tool call toolName={} correlationId={}",
                    toolCall.name(), reviewContext.correlationId());
            ToolResult rejectedResult = ToolResult.rejected("Tool is not allow-listed");
            appendAndRecord(reviewContext, transcript, turn, iteration, toolCall, rejectedResult);
            agentMetrics.recordToolCall(toolCall.name(), false);
            return null;
        }
        JsonSchemaGuard.ValidationResult validation = schemaGuard.validate(tool.jsonSchema(), toolCall.arguments());
        if (!validation.valid()) {
            ToolResult rejectedResult = ToolResult.rejected(validation.error());
            appendAndRecord(reviewContext, transcript, turn, iteration, toolCall, rejectedResult);
            agentMetrics.recordToolCall(toolCall.name(), false);
            return null;
        }
        int repeatedCalls = callCounts.merge(toolCall.fingerprint(), 1, Integer::sum);
        if (repeatedCalls > bounds.repeatedCallLimit()) {
            LOGGER.warn("Agent oscillation detected toolName={} correlationId={}",
                    toolCall.name(), reviewContext.correlationId());
            return STOP_OSCILLATION;
        }
        ToolResult toolResult = tool.execute(toolCall, reviewContext);
        appendAndRecord(reviewContext, transcript, turn, iteration, toolCall, toolResult);
        agentMetrics.recordToolCall(toolCall.name(), toolResult.successful());
        return null;
    }

    private void appendAndRecord(
            ReviewContext reviewContext,
            List<LlmMessage> transcript,
            LlmTurn turn,
            int iteration,
            ToolCall toolCall,
            ToolResult toolResult) {
        transcript.add(LlmMessage.tool(toolCall.id(), toolResult.content()));
        agentStepSink.record(new AgentStep(
                reviewContext.jobId(),
                iteration,
                toolCall.name(),
                toolCall.arguments(),
                toolResult.summary(),
                turn.inputTokens(),
                turn.outputTokens(),
                turn.costMicros(),
                turn.latencyMillis(),
                Span.current().getSpanContext().getTraceId()));
    }

    private void recordFinalStep(
            ReviewContext reviewContext,
            int iteration,
            LlmTurn turn,
            ReviewOutput output) {
        agentStepSink.record(new AgentStep(
                reviewContext.jobId(),
                iteration,
                "FINAL_ANSWER",
                objectMapper.createObjectNode(),
                "Validated findings: " + output.findings().size(),
                turn.inputTokens(),
                turn.outputTokens(),
                turn.costMicros(),
                turn.latencyMillis(),
                Span.current().getSpanContext().getTraceId()));
    }

    private AgentRunResult stoppedResult(
            String stopReason,
            int iterations,
            int totalTokens,
            long totalCostMicros) {
        agentMetrics.recordIterations(iterations);
        return new AgentRunResult(new ReviewOutput(List.of()), stopReason, iterations, totalTokens, totalCostMicros);
    }

    private Map<String, JsonNode> toolSchemas() {
        Map<String, JsonNode> schemas = new LinkedHashMap<>();
        for (Tool tool : allowedTools.values()) {
            schemas.put(tool.name(), tool.jsonSchema());
        }
        return schemas;
    }

    private Map<String, Tool> indexTools(List<Tool> tools) {
        Map<String, Tool> indexedTools = new LinkedHashMap<>();
        for (Tool tool : tools) {
            Tool previousTool = indexedTools.put(tool.name(), tool);
            if (previousTool != null) {
                throw new IllegalArgumentException("Duplicate tool name: " + tool.name());
            }
        }
        return Map.copyOf(indexedTools);
    }

    private String buildTask(ReviewContext reviewContext) {
        return "Review repository " + reviewContext.metadata().reference().repositoryKey()
                + " pull request " + reviewContext.metadata().reference().pullRequestNumber()
                + " at head SHA " + reviewContext.metadata().headSha() + ".";
    }
}
