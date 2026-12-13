package com.deepak.prreview.agent;

import com.deepak.prreview.common.AgentException;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;

public final class FakeLlmClient implements LlmClient {

    private final Deque<LlmTurn> scriptedTurns;

    public FakeLlmClient(Collection<LlmTurn> scriptedTurns) {
        this.scriptedTurns = new ArrayDeque<>(scriptedTurns);
    }

    @Override
    public LlmTurn next(LlmRequest request) {
        LlmTurn nextTurn = scriptedTurns.pollFirst();
        if (nextTurn == null) {
            throw new AgentException("Fake LLM script is exhausted");
        }
        return nextTurn;
    }
}
