package com.deepak.prreview.worker;

import com.deepak.prreview.common.ReviewFinding;
import com.deepak.prreview.common.ReviewContext;
import com.deepak.prreview.common.ReviewOutput;
import com.deepak.prreview.agent.ToolCall;
import com.deepak.prreview.connectors.PostReviewCommentTool;
import com.fasterxml.jackson.databind.ObjectMapper;

public final class ReviewActionService {

    private final PostReviewCommentTool postReviewCommentTool;
    private final ObjectMapper objectMapper;

    public ReviewActionService(
            PostReviewCommentTool postReviewCommentTool,
            ObjectMapper objectMapper) {
        this.postReviewCommentTool = postReviewCommentTool;
        this.objectMapper = objectMapper;
    }

    public void publish(ReviewContext reviewContext, ReviewOutput output) {
        String body = renderReview(output);
        com.fasterxml.jackson.databind.node.ObjectNode arguments = objectMapper.createObjectNode();
        arguments.put("body", body);
        postReviewCommentTool.execute(
                new ToolCall("publish-final-review", postReviewCommentTool.name(), arguments),
                reviewContext);
    }

    private String renderReview(ReviewOutput output) {
        StringBuilder review = new StringBuilder("## Automated review\n\n");
        if (output.findings().isEmpty()) {
            review.append("No actionable findings.\n");
            return review.toString();
        }
        for (ReviewFinding finding : output.findings()) {
            review.append("- **")
                    .append(finding.severity())
                    .append(" / ")
                    .append(finding.dimension())
                    .append("** `")
                    .append(finding.filePath())
                    .append(':')
                    .append(finding.line())
                    .append("`: ")
                    .append(finding.problem())
                    .append(" Impact: ")
                    .append(finding.impact())
                    .append(" Fix: ")
                    .append(finding.fix())
                    .append('\n');
        }
        return review.toString();
    }

}
