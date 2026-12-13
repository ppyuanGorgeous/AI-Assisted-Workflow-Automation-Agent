package com.deepak.prreview.agent;

import java.time.Duration;

public record AgentBounds(
        int maxToolIterations,
        int maxTokensPerReview,
        long maxCostMicrosPerReview,
        Duration maxWallClockPerReview,
        int repeatedCallLimit) {

    public AgentBounds {
        if (maxToolIterations < 1
                || maxTokensPerReview < 1
                || maxCostMicrosPerReview < 1
                || maxWallClockPerReview.isNegative()
                || maxWallClockPerReview.isZero()
                || repeatedCallLimit < 1) {
            throw new IllegalArgumentException("All agent bounds must be positive");
        }
    }

    public static AgentBounds productionDefaults() {
        return new AgentBounds(8, 32_000, 500_000, Duration.ofMinutes(10), 2);
    }
}
