package com.deepak.prreview.agent;

import java.util.List;

public record LlmTurn(
        List<ToolCall> toolCalls,
        String finalJson,
        int inputTokens,
        int outputTokens,
        long costMicros,
        long latencyMillis) {

    public LlmTurn {
        toolCalls = List.copyOf(toolCalls);
    }

    public boolean hasFinalAnswer() {
        return finalJson != null && !finalJson.isBlank();
    }
}
