package com.deepak.prreview.agent;

public final class NoOpAgentMetrics implements AgentMetrics {

    @Override
    public void recordLlmUsage(int inputTokens, int outputTokens, long costMicros) {
    }

    @Override
    public void recordToolCall(String toolName, boolean successful) {
    }

    @Override
    public void recordIterations(int iterations) {
    }
}
