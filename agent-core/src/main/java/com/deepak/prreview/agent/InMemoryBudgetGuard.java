package com.deepak.prreview.agent;

import com.deepak.prreview.common.BudgetExceededException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class InMemoryBudgetGuard implements BudgetGuard {

    private final int tokenLimit;
    private final long costLimitMicros;
    private final Map<UUID, Usage> usageByJob = new HashMap<>();

    public InMemoryBudgetGuard(int tokenLimit, long costLimitMicros) {
        this.tokenLimit = tokenLimit;
        this.costLimitMicros = costLimitMicros;
    }

    @Override
    public synchronized void reserve(UUID jobId, int tokens, long costMicros) {
        Usage currentUsage = usageByJob.getOrDefault(jobId, new Usage(0, 0));
        int updatedTokens = currentUsage.tokens() + tokens;
        long updatedCostMicros = currentUsage.costMicros() + costMicros;
        if (updatedTokens > tokenLimit || updatedCostMicros > costLimitMicros) {
            throw new BudgetExceededException("Review token or cost budget exhausted");
        }
        usageByJob.put(jobId, new Usage(updatedTokens, updatedCostMicros));
    }

    private record Usage(int tokens, long costMicros) {
    }
}
