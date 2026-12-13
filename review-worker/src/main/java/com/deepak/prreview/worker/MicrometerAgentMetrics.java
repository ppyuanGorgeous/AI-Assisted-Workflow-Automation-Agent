package com.deepak.prreview.worker;

import com.deepak.prreview.agent.AgentMetrics;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;

public final class MicrometerAgentMetrics implements AgentMetrics {

    private final MeterRegistry meterRegistry;
    private final DistributionSummary iterations;

    public MicrometerAgentMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.iterations = DistributionSummary.builder("agent_iterations_per_review")
                .register(meterRegistry);
    }

    @Override
    public void recordLlmUsage(int inputTokens, int outputTokens, long costMicros) {
        meterRegistry.counter("llm_tokens_total", "direction", "input").increment(inputTokens);
        meterRegistry.counter("llm_tokens_total", "direction", "output").increment(outputTokens);
        meterRegistry.counter("llm_cost_micros_total").increment(costMicros);
    }

    @Override
    public void recordToolCall(String toolName, boolean successful) {
        meterRegistry.counter(
                "tool_calls_total",
                "tool_name",
                toolName,
                "successful",
                Boolean.toString(successful)).increment();
    }

    @Override
    public void recordIterations(int iterationCount) {
        iterations.record(iterationCount);
    }
}
