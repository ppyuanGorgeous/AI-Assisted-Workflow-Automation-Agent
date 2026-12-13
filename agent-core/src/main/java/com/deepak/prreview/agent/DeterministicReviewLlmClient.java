package com.deepak.prreview.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;

public final class DeterministicReviewLlmClient implements LlmClient {

    private static final String FINAL_REVIEW = """
            {
              "findings": [
                {
                  "dimension": "RELIABILITY",
                  "severity": "SHOULD_FIX",
                  "filePath": "src/InvoiceService.java",
                  "line": 3,
                  "problem": "The existence check and charge are not atomic.",
                  "impact": "Concurrent retries can both charge the same invoice.",
                  "fix": "Claim the idempotency key in the same transaction before calling the payment provider."
                }
              ]
            }
            """;

    private final ObjectMapper objectMapper;

    public DeterministicReviewLlmClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public LlmTurn next(LlmRequest request) {
        if (request.messages().size() == 1) {
            ToolCall toolCall = new ToolCall(
                    "fixture-call-1",
                    "FetchPullRequestDiff",
                    objectMapper.createObjectNode());
            return new LlmTurn(List.of(toolCall), null, 100, 20, 0, 1);
        }
        return new LlmTurn(List.of(), FINAL_REVIEW, 160, 120, 0, 1);
    }
}
