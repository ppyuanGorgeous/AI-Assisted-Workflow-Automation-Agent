package com.deepak.prreview.agent;

public interface LlmClient {

    LlmTurn next(LlmRequest request);
}
