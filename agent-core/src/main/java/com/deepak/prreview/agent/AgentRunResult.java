package com.deepak.prreview.agent;

import com.deepak.prreview.common.ReviewOutput;

public record AgentRunResult(
        ReviewOutput output,
        String stopReason,
        int iterations,
        int totalTokens,
        long totalCostMicros) {
}
