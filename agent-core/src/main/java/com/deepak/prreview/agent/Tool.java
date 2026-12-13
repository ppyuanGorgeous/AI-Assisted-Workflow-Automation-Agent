package com.deepak.prreview.agent;

import com.deepak.prreview.common.ReviewContext;
import com.fasterxml.jackson.databind.JsonNode;

public interface Tool {

    String name();

    JsonNode jsonSchema();

    ToolResult execute(ToolCall toolCall, ReviewContext reviewContext);

    default boolean writesExternalState() {
        return false;
    }
}
