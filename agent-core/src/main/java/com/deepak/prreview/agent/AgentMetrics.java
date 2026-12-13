package com.deepak.prreview.agent;

public interface AgentMetrics {

    void recordLlmUsage(int inputTokens, int outputTokens, long costMicros);

    void recordToolCall(String toolName, boolean successful);

    void recordIterations(int iterations);
}
