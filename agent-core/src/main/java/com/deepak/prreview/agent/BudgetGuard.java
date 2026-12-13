package com.deepak.prreview.agent;

import java.util.UUID;

public interface BudgetGuard {

    void reserve(UUID jobId, int tokens, long costMicros);
}
