package com.deepak.prreview.agent;

public record ToolResult(boolean successful, String content, String summary) {

    public static ToolResult success(String content, String summary) {
        return new ToolResult(true, content, summary);
    }

    public static ToolResult rejected(String reason) {
        return new ToolResult(false, reason, reason);
    }
}
