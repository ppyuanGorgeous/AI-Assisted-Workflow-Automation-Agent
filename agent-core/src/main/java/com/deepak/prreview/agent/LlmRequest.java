package com.deepak.prreview.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;

public record LlmRequest(
        String instructions,
        Map<String, JsonNode> toolSchemas,
        List<LlmMessage> messages,
        int maxOutputTokens) {

    public LlmRequest {
        toolSchemas = Map.copyOf(toolSchemas);
        messages = List.copyOf(messages);
    }
}
