package com.deepak.prreview.worker;

import com.deepak.prreview.agent.BudgetGuard;
import com.deepak.prreview.common.BudgetExceededException;
import java.time.Duration;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;

public final class RedisBudgetGuard implements BudgetGuard {

    private static final Duration REVIEW_BUDGET_TTL = Duration.ofHours(24);

    private final StringRedisTemplate redisTemplate;
    private final int maxTokens;
    private final long maxCostMicros;

    public RedisBudgetGuard(StringRedisTemplate redisTemplate, int maxTokens, long maxCostMicros) {
        this.redisTemplate = redisTemplate;
        this.maxTokens = maxTokens;
        this.maxCostMicros = maxCostMicros;
    }

    @Override
    public void reserve(UUID jobId, int tokens, long costMicros) {
        String tokenKey = "review:" + jobId + ":tokens";
        String costKey = "review:" + jobId + ":cost_micros";
        Long updatedTokens = redisTemplate.opsForValue().increment(tokenKey, tokens);
        Long updatedCost = redisTemplate.opsForValue().increment(costKey, costMicros);
        redisTemplate.expire(tokenKey, REVIEW_BUDGET_TTL);
        redisTemplate.expire(costKey, REVIEW_BUDGET_TTL);
        if (updatedTokens == null || updatedCost == null) {
            throw new BudgetExceededException("Redis budget update failed closed");
        }
        if (updatedTokens > maxTokens || updatedCost > maxCostMicros) {
            throw new BudgetExceededException("Review token or cost budget exhausted");
        }
    }
}
