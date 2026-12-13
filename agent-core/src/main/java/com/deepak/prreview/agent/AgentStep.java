package com.deepak.prreview.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;

public record AgentStep(
        UUID jobId,
        int iteration,
        String toolName,
        JsonNode toolArguments,
        String toolResultSummary,
        int tokensInput,
        int tokensOutput,
        long costMicros,
        long latencyMillis,
        String traceId) {
}
