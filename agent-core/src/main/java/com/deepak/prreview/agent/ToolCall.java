package com.deepak.prreview.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;

public record ToolCall(String id, String name, JsonNode arguments) {

    public String fingerprint() {
        return name + ":" + arguments.toString();
    }

    public ToolCall {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(arguments, "arguments");
    }
}
